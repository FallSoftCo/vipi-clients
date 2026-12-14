import Foundation
import SwiftUI
import UIKit
import VipiCore
import WebKit
import XCTest
@testable import Vipi

// MARK: - Subclasses for Driving Real UIKit Pan Gesture Recognizer Delegates

@MainActor
private final class MockMessagePan: MessagePan.Pan {
    var mockVelocity: CGPoint = .zero
    var mockTranslation: CGPoint = .zero
    var mockState: UIGestureRecognizer.State = .possible

    override func velocity(in view: UIView?) -> CGPoint { mockVelocity }
    override func translation(in view: UIView?) -> CGPoint { mockTranslation }
    override var state: UIGestureRecognizer.State {
        get { mockState }
        set { mockState = newValue }
    }
}

@MainActor
private final class MockArtifactPan: ConversationArtifactSwipeGesture.Pan {
    var mockVelocity: CGPoint = .zero
    var mockTranslation: CGPoint = .zero
    var mockState: UIGestureRecognizer.State = .possible

    override func velocity(in view: UIView?) -> CGPoint { mockVelocity }
    override func translation(in view: UIView?) -> CGPoint { mockTranslation }
    override var state: UIGestureRecognizer.State {
        get { mockState }
        set { mockState = newValue }
    }
}

@MainActor
final class ImmersionBrowserAndVisionGestureTests: XCTestCase {
    // MARK: - 1. Real ImmersionWKWebView.Coordinator Security & Bridge Invariants on Simulator

    func testImmersionWKWebViewCoordinatorNonPersistentPolicySubframeDropAndPopupBlocking() async throws {
        let initialURL = try XCTUnwrap(URL(string: "https://example.com/article"))
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in text == "coffee" ? "café" : text }
        )
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .incremental)
        defer { immersion.close() }

        let speech = SpeechPlayback()
        defer { speech.close() }

        let model = ImmersionBrowserModel(
            initialURL: initialURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental
        )
        let proxy = ImmersionWebViewProxy()
        var openedExternalURLs: [URL] = []
        let coordinator = ImmersionWKWebView.Coordinator(
            model: model,
            proxy: proxy,
            openExternal: { openedExternalURLs.append($0) }
        )
        let webView = ImmersionWKWebView.makeConfiguredWebView(
            initialURL: initialURL,
            model: model,
            proxy: proxy,
            coordinator: coordinator,
            loadInitialURL: false
        )
        defer {
            coordinator.invalidate(webView: webView)
            model.teardown()
        }

        // Ephemeral non-persistent data store MUST be enforced (zero cookies/history persisted to disk).
        XCTAssertFalse(webView.configuration.websiteDataStore.isPersistent)
        XCTAssertTrue(webView.navigationDelegate === coordinator)
        XCTAssertTrue(webView.uiDelegate === coordinator)

        // Blocked navigation schemes & SSRF/private/loopback/octal/hex IPv4 literals MUST cancel!
        let blockedURLs = [
            "http://example.com/insecure",
            "file:///etc/passwd",
            "javascript:alert(1)",
            "data:text/html,<h1>pwn</h1>",
            "https://127.0.0.1/secret",
            "https://169.254.169.254/latest/meta-data/",
            "https://0177.0.0.1/",
            "https://0x7f000001/",
            "https://0x7f.0.0.1/",
            "https://127.1/"
        ]
        for raw in blockedURLs {
            let url = try XCTUnwrap(URL(string: raw), raw)
            let policy = coordinator.evaluateNavigationPolicy(
                url: url, navigationType: .linkActivated, targetIsMainFrame: true)
            XCTAssertEqual(policy, .cancel, "Expected .cancel for \(raw)")
        }

        // Allowed URLs: about:blank and public HTTPS.
        XCTAssertEqual(
            coordinator.evaluateNavigationPolicy(
                url: URL(string: "about:blank"), navigationType: .other, targetIsMainFrame: true),
            .allow
        )
        XCTAssertEqual(
            coordinator.evaluateNavigationPolicy(
                url: URL(string: "https://example.com/page"), navigationType: .linkActivated, targetIsMainFrame: true),
            .allow
        )

        // Main-frame link-activated mailto:/tel: cancels in-webview load and routes to openExternal.
        let mailto = URL(string: "mailto:hello@example.com")!
        XCTAssertEqual(
            coordinator.evaluateNavigationPolicy(url: mailto, navigationType: .linkActivated, targetIsMainFrame: true),
            .cancel
        )
        XCTAssertEqual(openedExternalURLs, [mailto])

        // userContentController / handleScriptMessage MUST drop subframe (!isMainFrame) bridge messages!
        model.mode = .reader
        model.pendingReaderRequestID = "req-1"
        let articlePayload = """
            {"type":"readerArticle","requestId":"req-1","title":"Coffee Guide","byline":"Maya","siteName":"Example","url":"https://example.com/article","isReaderable":true,"paragraphs":[{"id":"p1","kind":"paragraph","text":"Morning coffee smells wonderful."}]}
            """
        coordinator.handleScriptMessage(name: "vipiImmersion", body: articlePayload, isMainFrame: false)
        XCTAssertNil(model.readerArticle)

        // Wrong handler name is also dropped even on main frame.
        coordinator.handleScriptMessage(name: "otherBridge", body: articlePayload, isMainFrame: true)
        XCTAssertNil(model.readerArticle)

        // Valid main-frame readerArticle message updates model.readerArticle!
        coordinator.handleScriptMessage(name: "vipiImmersion", body: articlePayload, isMainFrame: true)
        XCTAssertEqual(model.readerArticle?.title, "Coffee Guide")
        XCTAssertEqual(model.readerArticle?.paragraphs.count, 1)

        // REAL WKWebView navigation & real JS message handler delivery on Simulator!
        // 1. Real HTML page with an <iframe srcdoc> attempting to spoof vipiImmersion from a subframe MUST be dropped,
        //    while a real main-frame postMessage fires Coordinator.userContentController(_:didReceive:)!
        let html = """
            <!doctype html>
            <html><head><title>Real WebKit Page</title></head><body>
            <p>Morning coffee smells wonderful.</p>
            <iframe srcdoc="<script>try{window.webkit.messageHandlers.vipiImmersion.postMessage('{\\\"type\\\":\\\"readerArticle\\\",\\\"requestId\\\":\\\"req-live\\\",\\\"title\\\":\\\"SPOOFED SUBFRAME\\\",\\\"isReaderable\\\":true,\\\"paragraphs\\\":[]}');}catch(e){}</script>"></iframe>
            </body></html>
            """
        model.readerArticle = nil
        model.pendingReaderRequestID = "req-live"
        webView.loadHTMLString(html, baseURL: initialURL)
        for _ in 0..<30 where model.pageTitle != "Real WebKit Page" {
            try await Task.sleep(for: .milliseconds(50))
        }
        XCTAssertEqual(model.pageTitle, "Real WebKit Page")
        // Subframe spoof MUST NOT have populated readerArticle!
        XCTAssertNil(model.readerArticle)

        // Now send a REAL main-frame message through WKWebView's .defaultClient world!
        model.mode = .reader
        model.pendingReaderRequestID = "req-live"
        let livePayload =
            #"{"type":"readerArticle","requestId":"req-live","title":"Live Main Frame","isReaderable":true,"paragraphs":[{"id":"p1","kind":"paragraph","text":"Coffee"}]}"#
        _ = try? await webView.evaluateJavaScript(
            "window.webkit.messageHandlers.vipiImmersion.postMessage(\(String(reflecting: livePayload)));",
            in: nil,
            in: .defaultClient
        )
        for _ in 0..<20 where model.readerArticle == nil {
            try await Task.sleep(for: .milliseconds(25))
        }
        XCTAssertEqual(model.readerArticle?.title, "Live Main Frame")

        // Real WKWebView blocked navigation (http:// and https://127.0.0.1) triggers real decidePolicyFor -> .cancel!
        webView.load(URLRequest(url: URL(string: "http://example.com/blocked")!))
        for _ in 0..<40 where webView.isLoading || webView.url?.scheme == "http" {
            try await Task.sleep(for: .milliseconds(50))
        }
        XCTAssertNotEqual(webView.url?.scheme, "http")
        XCTAssertEqual(webView.url, initialURL)

        // createWebViewWith / handleCreateWebView blocks non-HTTPS / SSRF / subframe popups and always returns nil.
        let urlBeforePopups = webView.url
        for badPopup in ["http://example.com/pop", "javascript:alert(1)", "https://127.0.0.1/pop"] {
            let created = coordinator.handleCreateWebView(
                in: webView,
                url: URL(string: badPopup),
                navigationType: .linkActivated,
                sourceIsMainFrame: true,
                targetFrameIsNil: true
            )
            XCTAssertNil(created)
            XCTAssertEqual(webView.url, urlBeforePopups)
        }

        // Lifecycle callbacks update model flags cleanly.
        coordinator.webView(webView, didStartProvisionalNavigation: nil)
        XCTAssertFalse(model.loadFailed)
        coordinator.webView(
            webView, didFailProvisionalNavigation: nil,
            withError: NSError(domain: NSURLErrorDomain, code: NSURLErrorCancelled))
        XCTAssertFalse(model.loadFailed)
        coordinator.webView(
            webView, didFail: nil,
            withError: NSError(domain: NSURLErrorDomain, code: NSURLErrorTimedOut))
        XCTAssertTrue(model.loadFailed)
        coordinator.webView(webView, didFinish: nil)

        // Render ImmersionBrowserView SwiftUI chrome with valid non-degenerate layout.
        let browserHost = UIHostingController(
            rootView: ImmersionBrowserView(
                initialURL: initialURL,
                immersion: immersion,
                speech: speech,
                knownLanguage: "en",
                targetLanguage: "es",
                initialMode: .incremental,
                onClose: {}
            )
        )
        let browserSize = browserHost.sizeThatFits(in: CGSize(width: 390, height: 844))
        XCTAssertGreaterThanOrEqual(browserSize.width, 320)
        XCTAssertGreaterThanOrEqual(browserSize.height, 400)
    }

    // MARK: - 2. Real Apple Vision OCR on Simulator (`LocalPhotoVision.swift`)

    func testLocalPhotoVisionRecognizesRenderedSignTextOnSimulator() async throws {
        // Render a crisp, high-contrast sign ("OPEN 9:00 AM") into a real CGImage.
        let size = CGSize(width: 800, height: 300)
        let image = UIGraphicsImageRenderer(size: size).image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(origin: .zero, size: size))
            let paragraph = NSMutableParagraphStyle()
            paragraph.alignment = .center
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.boldSystemFont(ofSize: 84),
                .foregroundColor: UIColor.black,
                .paragraphStyle: paragraph
            ]
            NSString(string: "OPEN 9:00 AM").draw(
                in: CGRect(x: 20, y: 95, width: 760, height: 120), withAttributes: attrs)
        }
        let cgImage = try XCTUnwrap(image.cgImage)

        // 2A. Run REAL scoped accurate OCR directly via Apple Vision on Simulator!
        let snapshot = LocalPhotoVision.runScopedAccurateOCR(
            in: cgImage, practiceLanguage: "en", nativeLanguage: "es")
        let combined = snapshot.lines.map(\.text).joined(separator: " ").uppercased()
        XCTAssertFalse(snapshot.lines.isEmpty, "Vision OCR must detect rendered text on Simulator")
        XCTAssertTrue(combined.contains("OPEN"), "Expected 'OPEN' in OCR output: \(combined)")
        XCTAssertTrue(combined.contains("9:00"), "Expected '9:00' in OCR output: \(combined)")
        XCTAssertFalse(snapshot.mergedBlocks.isEmpty)

        // 2B. Run REAL LocalPhotoVision actor pipeline with encrypted MessageVault cache!
        let account = UUID()
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("vision-ocr-\(UUID())")
        let vault = try MessageVault(account: account, directory: folder)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: folder)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let vision = LocalPhotoVision()
        let attID = "sign-\(UUID().uuidString)"
        let metadata = await vision.analyze(image: cgImage, attachmentID: attID, vault: vault)
        let recognizedText = metadata.tags.map(\.label).joined(separator: " ").uppercased()
        XCTAssertTrue(
            recognizedText.contains("OPEN") || recognizedText.contains("9:00"),
            "Expected sign text in LocalPhotoVision.analyze tags: \(metadata.tags.map(\.label))"
        )
        // Second call serves from encrypted PhotoVisionCache.
        let cached = await vision.analyze(image: cgImage, attachmentID: attID, vault: vault)
        XCTAssertEqual(cached, metadata)

        let sceneSnapshot = await vision.recognizeSceneText(
            in: cgImage, attachmentID: attID, practiceLanguage: "en", nativeLanguage: "es")
        XCTAssertFalse(sceneSnapshot.lines.isEmpty)

        await vision.cancelAndPurge(attachmentIDs: [attID], vault: vault)
        let purged = await vision.isPurged(attID)
        XCTAssertTrue(purged)
        XCTAssertNil(PhotoVisionCache.load(attachmentID: attID, vault: vault))

        await vision.handleMemoryWarning()
        await vision.reset()
        let purgedAfterReset = await vision.isPurged(attID)
        XCTAssertFalse(purgedAfterReset)
    }

    // MARK: - 3. Real UIKit Gesture Delegates (`MessageSwipeGestures.swift` & `ChatArtifactPager.swift`)

    func testMessagePanDelegateEnforcesUnidirectionalSwipeRightAndBlocksOutgoingSwipeLeft() {
        let hostView = UIView(frame: CGRect(x: 0, y: 0, width: 390, height: 120))
        let pan = MockMessagePan()
        hostView.addGestureRecognizer(pan)
        pan.startedAt = ProcessInfo.processInfo.systemUptime
        pan.startWindowX = 160
        pan.windowWidth = 390

        // Outgoing bubble, LTR: swipe-right begins, swipe-left MUST NEVER begin (frees Chat -> Plans paging)!
        let outgoingLTR = MessagePan.Delegate(outgoing: true, rtl: false)
        pan.mockVelocity = CGPoint(x: 320, y: 10)
        XCTAssertTrue(outgoingLTR.gestureRecognizerShouldBegin(pan))
        pan.mockVelocity = CGPoint(x: -320, y: 10)
        XCTAssertFalse(outgoingLTR.gestureRecognizerShouldBegin(pan))

        // Incoming bubble, LTR: swipe-right begins, swipe-left rejected.
        let incomingLTR = MessagePan.Delegate(outgoing: false, rtl: false)
        pan.mockVelocity = CGPoint(x: 280, y: 20)
        XCTAssertTrue(incomingLTR.gestureRecognizerShouldBegin(pan))
        pan.mockVelocity = CGPoint(x: -280, y: 20)
        XCTAssertFalse(incomingLTR.gestureRecognizerShouldBegin(pan))

        // Vertical scroll dominance rejected.
        pan.mockVelocity = CGPoint(x: 100, y: 200)
        XCTAssertFalse(incomingLTR.gestureRecognizerShouldBegin(pan))

        // Stale touch (> 0.35s) rejected.
        pan.mockVelocity = CGPoint(x: 300, y: 0)
        pan.startedAt = ProcessInfo.processInfo.systemUptime - 0.5
        XCTAssertFalse(incomingLTR.gestureRecognizerShouldBegin(pan))
        pan.startedAt = ProcessInfo.processInfo.systemUptime

        // Back-edge zone (< 20pt on leading edge) rejected so NavigationStack pop-back wins!
        pan.startWindowX = 12
        XCTAssertFalse(incomingLTR.gestureRecognizerShouldBegin(pan))
        XCTAssertFalse(incomingLTR.gestureRecognizer(pan, shouldBeRequiredToFailBy: UIScreenEdgePanGestureRecognizer()))
        pan.startWindowX = 160
        XCTAssertTrue(incomingLTR.gestureRecognizer(pan, shouldBeRequiredToFailBy: UIScreenEdgePanGestureRecognizer()))
        XCTAssertFalse(incomingLTR.gestureRecognizer(pan, shouldRecognizeSimultaneouslyWith: UIPanGestureRecognizer()))
        XCTAssertFalse(incomingLTR.gestureRecognizer(pan, shouldRequireFailureOf: UIPanGestureRecognizer()))

        // RTL mirror: swipe-left (vx < 0) IS logical swipe-right, swipe-right (vx > 0) rejected!
        let outgoingRTL = MessagePan.Delegate(outgoing: true, rtl: true)
        pan.startWindowX = 200
        pan.mockVelocity = CGPoint(x: -320, y: 10)
        XCTAssertTrue(outgoingRTL.gestureRecognizerShouldBegin(pan))
        pan.mockVelocity = CGPoint(x: 320, y: 10)
        XCTAssertFalse(outgoingRTL.gestureRecognizerShouldBegin(pan))
        // RTL back-edge is near right edge (x >= 390 - 20).
        pan.startWindowX = 380
        pan.mockVelocity = CGPoint(x: -320, y: 10)
        XCTAssertFalse(outgoingRTL.gestureRecognizerShouldBegin(pan))
    }

    func testConversationArtifactSwipeGestureDelegateAndHorizontalScrollAncestor() {
        // 1. hasHorizontallyScrollableAncestor detection
        let root = UIView(frame: CGRect(x: 0, y: 0, width: 390, height: 800))
        let hScroll = UIScrollView(frame: CGRect(x: 0, y: 0, width: 390, height: 60))
        hScroll.contentSize = CGSize(width: 720, height: 60)
        let chip = UIView(frame: CGRect(x: 10, y: 10, width: 80, height: 40))
        hScroll.addSubview(chip)
        root.addSubview(hScroll)
        XCTAssertTrue(ConversationArtifactSwipeGesture.Pan.hasHorizontallyScrollableAncestor(chip, stoppingAt: root))

        hScroll.isScrollEnabled = false
        XCTAssertFalse(ConversationArtifactSwipeGesture.Pan.hasHorizontallyScrollableAncestor(chip, stoppingAt: root))
        hScroll.isScrollEnabled = true

        let vScroll = UIScrollView(frame: CGRect(x: 0, y: 100, width: 390, height: 500))
        vScroll.contentSize = CGSize(width: 390, height: 2000)
        let bubble = UIView(frame: CGRect(x: 20, y: 20, width: 200, height: 60))
        vScroll.addSubview(bubble)
        root.addSubview(vScroll)
        XCTAssertFalse(ConversationArtifactSwipeGesture.Pan.hasHorizontallyScrollableAncestor(bubble, stoppingAt: root))

        // 2. Delegate gestureRecognizerShouldBegin across pages 0/1/2, < 28pt edge, vertical, horizontal scroll, RTL!
        let pan = MockArtifactPan()
        root.addGestureRecognizer(pan)
        pan.startWindowX = 180
        pan.windowWidth = 390
        pan.startedInsideHorizontalScrollView = false

        // Page 0 (Chat, LTR): ONLY swipe-left (vx < 0) begins; swipe-right yields to reply!
        let chatDelegate = ConversationArtifactSwipeGesture.Delegate(enabled: true, currentPageIndex: 0, rtl: false)
        pan.mockVelocity = CGPoint(x: -400, y: 20)
        XCTAssertTrue(chatDelegate.gestureRecognizerShouldBegin(pan))
        pan.mockVelocity = CGPoint(x: 400, y: 20)
        XCTAssertFalse(chatDelegate.gestureRecognizerShouldBegin(pan))

        // Page 0 left-edge (< 28pt) MUST yield to NavigationStack pop-back!
        pan.startWindowX = 20
        pan.mockVelocity = CGPoint(x: -400, y: 0)
        XCTAssertFalse(chatDelegate.gestureRecognizerShouldBegin(pan))
        pan.startWindowX = 180

        // Inside horizontal scroll view MUST yield!
        pan.startedInsideHorizontalScrollView = true
        XCTAssertFalse(chatDelegate.gestureRecognizerShouldBegin(pan))
        pan.startedInsideHorizontalScrollView = false

        // Vertical dominance rejected.
        pan.mockVelocity = CGPoint(x: -200, y: 300)
        XCTAssertFalse(chatDelegate.gestureRecognizerShouldBegin(pan))

        // Page 1 (Plans): BOTH left & right horizontal swipes begin; screen-edge pop requires pager failure.
        let plansDelegate = ConversationArtifactSwipeGesture.Delegate(enabled: true, currentPageIndex: 1, rtl: false)
        pan.mockVelocity = CGPoint(x: -400, y: 0)
        XCTAssertTrue(plansDelegate.gestureRecognizerShouldBegin(pan))
        pan.mockVelocity = CGPoint(x: 400, y: 0)
        XCTAssertTrue(plansDelegate.gestureRecognizerShouldBegin(pan))
        XCTAssertTrue(
            plansDelegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: UIScreenEdgePanGestureRecognizer()))
        XCTAssertFalse(
            chatDelegate.gestureRecognizer(pan, shouldBeRequiredToFailBy: UIScreenEdgePanGestureRecognizer()))
        XCTAssertFalse(
            plansDelegate.gestureRecognizer(pan, shouldRecognizeSimultaneouslyWith: UIPanGestureRecognizer()))

        // Page 2 (Media): ONLY swipe-right (vx > 0) returns to Plans.
        let mediaDelegate = ConversationArtifactSwipeGesture.Delegate(enabled: true, currentPageIndex: 2, rtl: false)
        pan.mockVelocity = CGPoint(x: 400, y: 0)
        XCTAssertTrue(mediaDelegate.gestureRecognizerShouldBegin(pan))
        pan.mockVelocity = CGPoint(x: -400, y: 0)
        XCTAssertFalse(mediaDelegate.gestureRecognizerShouldBegin(pan))

        // RTL flip on Page 0: swipe-right (vx > 0 -> logicalVx < 0) advances Chat -> Plans!
        let chatRTL = ConversationArtifactSwipeGesture.Delegate(enabled: true, currentPageIndex: 0, rtl: true)
        pan.startWindowX = 200
        pan.mockVelocity = CGPoint(x: 400, y: 0)
        XCTAssertTrue(chatRTL.gestureRecognizerShouldBegin(pan))
        pan.mockVelocity = CGPoint(x: -400, y: 0)
        XCTAssertFalse(chatRTL.gestureRecognizerShouldBegin(pan))
        // RTL leading edge (>= 390 - 28 = 362) yields to NavigationStack pop!
        pan.startWindowX = 370
        pan.mockVelocity = CGPoint(x: 400, y: 0)
        XCTAssertFalse(chatRTL.gestureRecognizerShouldBegin(pan))

        // Disabled pager never begins.
        let disabled = ConversationArtifactSwipeGesture.Delegate(enabled: false, currentPageIndex: 1, rtl: false)
        pan.startWindowX = 180
        pan.mockVelocity = CGPoint(x: -400, y: 0)
        XCTAssertFalse(disabled.gestureRecognizerShouldBegin(pan))
    }
}
