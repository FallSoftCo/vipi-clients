import SwiftUI
import VipiCore
import WebKit

private struct OpenInImmersionBrowserKey: EnvironmentKey {
    static let defaultValue: (@MainActor (URL) -> Void)? = nil
}

extension EnvironmentValues {
    var openInImmersionBrowser: (@MainActor (URL) -> Void)? {
        get { self[OpenInImmersionBrowserKey.self] }
        set { self[OpenInImmersionBrowserKey.self] = newValue }
    }
}

private struct ActiveBrowserDestination: Identifiable {
    let id = UUID()
    let url: URL
}

extension View {
    func immersionBrowserHost(
        immersion: ConversationImmersion,
        speech: SpeechPlayback,
        autoplay: ChatAutoplay? = nil,
        knownLanguage: String,
        targetLanguage: String,
        initialMode: ImmersionMode
    ) -> some View {
        modifier(
            ImmersionBrowserHostModifier(
                immersion: immersion,
                speech: speech,
                autoplay: autoplay,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                initialMode: initialMode))
    }
}

struct ImmersionBrowserHostModifier: ViewModifier {
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    var autoplay: ChatAutoplay?
    let knownLanguage: String
    let targetLanguage: String
    let initialMode: ImmersionMode

    @Environment(\.openURL) private var openURL
    @Environment(ForegroundBannerBridge.self) private var bannerBridge: ForegroundBannerBridge?
    @State private var activeDestination: ActiveBrowserDestination?

    func body(content: Content) -> some View {
        content
            .environment(
                \.openInImmersionBrowser,
                { url in
                    if ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url.absoluteString) {
                        autoplay?.stop(speech: speech)
                        speech.stop()
                        activeDestination = ActiveBrowserDestination(url: url)
                    } else if ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(url.absoluteString) {
                        openURL(url)
                    }
                }
            )
            .onChange(of: bannerBridge?.dismissOverlayRequestID) { _, _ in
                if activeDestination != nil {
                    activeDestination = nil
                }
            }
            .onChange(of: activeDestination != nil) { _, open in
                bannerBridge?.isModalOverlayOpen = open
            }
            .fullScreenCover(item: $activeDestination) { destination in
                ImmersionBrowserView(
                    initialURL: destination.url,
                    immersion: immersion,
                    speech: speech,
                    knownLanguage: knownLanguage,
                    targetLanguage: targetLanguage,
                    initialMode: initialMode
                ) {
                    activeDestination = nil
                }
                .overlay(alignment: .top) {
                    if let bridge = bannerBridge, let banner = bridge.activeBanner {
                        ForegroundMessageBanner(title: banner.title, message: banner.message) {
                            activeDestination = nil
                            bridge.onTapBanner?()
                        }
                        .id(banner.id)
                    }
                }
            }
    }
}

struct ImmersionLinkPreviewRow: View {
    let preview: ChatFeatures.Preview
    let messageID: String
    let immersion: ConversationImmersion
    let reading: ChatReadingState
    var showThumbnail = true

    @Environment(\.openInImmersionBrowser) private var openInImmersionBrowser
    @Environment(\.openURL) private var openURL

    var body: some View {
        if let url = URL(string: preview.url) {
            if !showThumbnail {
                EmbeddedLinkCard(preview: preview, showThumbnail: false)
            } else {
                Button {
                    if let openInImmersionBrowser {
                        openInImmersionBrowser(url)
                    } else if ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(url.absoluteString) {
                        openURL(url)
                    }
                } label: {
                    ImmersedLinkCard(
                        preview: preview,
                        messageID: messageID,
                        immersion: immersion,
                        reading: reading,
                        showThumbnail: true)
                }
                .buttonStyle(.plain)
            }
        }
    }
}

struct ImmersionBrowserView: View {
    @State private var model: ImmersionBrowserModel
    @State private var webViewProxy = ImmersionWebViewProxy()
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let onClose: () -> Void

    init(
        initialURL: URL,
        immersion: ConversationImmersion,
        speech: SpeechPlayback,
        knownLanguage: String,
        targetLanguage: String,
        initialMode: ImmersionMode,
        onClose: @escaping () -> Void
    ) {
        self.onClose = onClose
        _model = State(
            initialValue: ImmersionBrowserModel(
                initialURL: initialURL,
                immersion: immersion,
                speech: speech,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                initialMode: initialMode))
    }

    var body: some View {
        VStack(spacing: 0) {
            chromeBar
            progressStrip
            statusBanners
            ZStack {
                if ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(model.currentURL.absoluteString) {
                    ImmersionWKWebView(
                        initialURL: model.currentURL,
                        model: model,
                        proxy: webViewProxy,
                        openExternal: { openURL($0) }
                    )
                    .allowsHitTesting(!model.isShowingReader)
                    .accessibilityHidden(model.isShowingReader)
                } else {
                    fallbackView(message: "Only secure HTTPS pages open in Vipi’s browser.")
                        .task(id: model.currentURL) {
                            model.handleLoadFailure()
                        }
                }

                if model.isShowingReader, let article = model.readerArticle {
                    ImmersionReaderView(article: article, model: model)
                        .transition(reduceMotion ? .opacity : .opacity)
                }

                if model.loadFailed && !model.isShowingReader {
                    fallbackView(
                        message: "Couldn’t load this page securely in Vipi. You can open it in Safari instead.")
                }
            }
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: model.isShowingReader)
        }
        .background(VipiDesign.canvas)
        .background { ConversationTranslationTask(immersion: model.browserImmersion) }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active {
                model.stopSpeech()
            }
        }
        .onDisappear { model.teardown() }
        .modifier(
            ImmersionQuotaSheetModifier(
                coordinator: model.activeQuotaCoordinator,
                hostTarget: .browser,
                visiblePausedItemIds: { [] }
            )
        )
    }

    private var chromeBar: some View {
        VStack(spacing: 6) {
            HStack(spacing: 4) {
                Button {
                    model.teardown()
                    onClose()
                } label: {
                    Image(systemName: "xmark")
                        .font(.body.weight(.semibold))
                        .frame(minWidth: 44, minHeight: 44)
                }
                .foregroundStyle(VipiDesign.ink)
                .accessibilityLabel("Close browser")
                .accessibilityIdentifier("immersion-browser-close")

                if model.canGoBack && !model.isShowingReader {
                    Button {
                        webViewProxy.goBack()
                    } label: {
                        Image(systemName: "chevron.backward")
                            .font(.body.weight(.semibold))
                            .frame(minWidth: 44, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .foregroundStyle(VipiDesign.ink)
                    .accessibilityLabel("Back")
                }

                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: model.displayTitle)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(1)
                        .truncationMode(.tail)
                    HStack(spacing: 4) {
                        Image(systemName: "lock.fill")
                            .font(.caption2)
                            .foregroundStyle(VipiDesign.secondary)
                            .accessibilityLabel("Secure HTTPS connection")
                        Text(verbatim: model.displayHost)
                            .font(.caption2)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                            .truncationMode(.middle)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Button {
                    model.toggleSpeech(
                        sendToPage: { webViewProxy.evaluateReceive($0) },
                        evaluateScript: { webViewProxy.evaluateScript($0) })
                } label: {
                    Image(systemName: model.isSpeaking ? "stop.fill" : "speaker.wave.2")
                        .font(.body.weight(.medium))
                        .frame(minWidth: 44, minHeight: 44)
                }
                .foregroundStyle(model.isSpeaking ? VipiDesign.accent : VipiDesign.ink)
                .opacity(model.canTapSpeak ? 1 : 0.4)
                .disabled(!model.canTapSpeak)
                .accessibilityLabel(model.isSpeaking ? "Stop listening" : "Listen")
                .accessibilityIdentifier("immersion-browser-speak")

                Button {
                    let target = model.currentURL
                    model.teardown()
                    if ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(target.absoluteString) {
                        openURL(target)
                    }
                    onClose()
                } label: {
                    Image(systemName: "safari")
                        .font(.body.weight(.medium))
                        .frame(minWidth: 44, minHeight: 44)
                }
                .foregroundStyle(VipiDesign.ink)
                .accessibilityLabel("Open in Safari")
                .accessibilityIdentifier("immersion-browser-safari")
            }
            .padding(.horizontal, 6)

            modeSwitcher
                .padding(.horizontal, 14)
                .padding(.bottom, 8)
        }
        .background(VipiDesign.surface)
    }

    private var modeSwitcher: some View {
        let activeMode: BrowserImmersionMode = model.readerExtracting ? .reader : model.mode
        return HStack(spacing: 4) {
            ForEach(BrowserImmersionMode.allCases, id: \.self) { option in
                let selected = activeMode == option
                Button {
                    model.selectMode(option) { json in
                        webViewProxy.evaluateReceive(json)
                    }
                } label: {
                    HStack(spacing: 5) {
                        if option == .reader && model.readerExtracting {
                            ProgressView()
                                .controlSize(.mini)
                                .tint(selected ? VipiDesign.onHighlight : VipiDesign.accent)
                        }
                        Text(modeLabel(for: option))
                            .font(.caption.weight(.semibold))
                            .lineLimit(1)
                    }
                    .foregroundStyle(selected ? VipiDesign.onHighlight : VipiDesign.ink)
                    .frame(maxWidth: .infinity, minHeight: 38)
                    .background(selected ? VipiDesign.accent : Color.clear, in: Capsule())
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selected ? [.isSelected] : [])
                .accessibilityLabel("Immersion mode: \(modeLabel(for: option))")
                .accessibilityIdentifier("immersion-browser-mode-\(option.rawValue)")
            }
        }
        .padding(3)
        .background(VipiDesign.subdued, in: Capsule())
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: model.mode)
    }

    @ViewBuilder private var progressStrip: some View {
        if model.estimatedProgress > 0 && model.estimatedProgress < 1 {
            ProgressView(value: model.estimatedProgress)
                .progressViewStyle(.linear)
                .tint(VipiDesign.accent)
                .frame(height: 2)
        } else {
            Divider().overlay(VipiDesign.separator)
        }
    }

    @ViewBuilder private var statusBanners: some View {
        if model.modelNotReady {
            let targetName = VipiLanguage.named(model.targetLanguage).localizedName
            HStack(spacing: 8) {
                Text("Offline \(targetName) translation isn’t downloaded yet. Showing original text.")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.ink)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(VipiDesign.subdued)
        }
        if model.isQuotaPaused, model.activeQuotaCoordinator?.showsSubtlePausedGlyph == true {
            HStack(spacing: 8) {
                Image(systemName: "sparkles")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                Text("Immersion paused")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.ink)
                Spacer(minLength: 0)
                Button("See unlimited") {
                    model.requestUnlockCheckout()
                }
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
                .frame(minHeight: 44)
                .accessibilityIdentifier("immersion-browser-unlock-button")
            }
            .padding(.horizontal, 14)
            .background(VipiDesign.surface)
            .overlay(alignment: .bottom) { Divider().overlay(VipiDesign.separator) }
        }
        if let hint = model.readerFallbackHint {
            HStack(spacing: 8) {
                Text(hint)
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                Spacer(minLength: 0)
                Button {
                    model.readerFallbackHint = nil
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Dismiss hint")
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 6)
            .background(VipiDesign.surface)
            .overlay(alignment: .bottom) { Divider().overlay(VipiDesign.separator) }
        }
    }

    private func modeLabel(for option: BrowserImmersionMode) -> String {
        switch option {
        case .off: return String(localized: "Off")
        case .shallow: return String(localized: "Shallow")
        case .reader: return String(localized: "Reader")
        }
    }

    private func fallbackView(message: LocalizedStringKey) -> some View {
        VStack(spacing: 16) {
            Text(message)
                .font(.body)
                .foregroundStyle(VipiDesign.ink)
                .multilineTextAlignment(.center)
            Button("Open in Safari") {
                let target = model.currentURL
                model.teardown()
                if ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(target.absoluteString) {
                    openURL(target)
                }
                onClose()
            }
            .buttonStyle(.borderedProminent)
            .tint(VipiDesign.accent)
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(VipiDesign.canvas)
    }
}

@MainActor final class ImmersionWebViewProxy {
    fileprivate weak var webView: WKWebView?
    func goBack() { webView?.goBack() }
    func evaluateReceive(_ json: String) {
        evaluateScript("window.__vipiImmersion && window.__vipiImmersion.receive(\(json));")
    }
    func evaluateScript(_ script: String) {
        webView?.evaluateJavaScript(script, in: nil, in: .defaultClient) { _ in }
    }
}

@MainActor private final class WeakImmersionMessageHandler: NSObject, WKScriptMessageHandler {
    weak var delegate: WKScriptMessageHandler?
    init(_ delegate: WKScriptMessageHandler) { self.delegate = delegate }

    func userContentController(
        _ userContentController: WKUserContentController,
        didReceive message: WKScriptMessage
    ) {
        delegate?.userContentController(userContentController, didReceive: message)
    }
}

struct ImmersionWKWebView: UIViewRepresentable {
    let initialURL: URL
    let model: ImmersionBrowserModel
    let proxy: ImmersionWebViewProxy
    let openExternal: (URL) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(model: model, proxy: proxy, openExternal: openExternal)
    }

    static func makeConfiguredWebView(
        initialURL: URL,
        model: ImmersionBrowserModel,
        proxy: ImmersionWebViewProxy,
        coordinator: Coordinator,
        loadInitialURL: Bool = true
    ) -> WKWebView {
        let controller = WKUserContentController()
        let domScript = ImmersionBrowserModel.loadDomScript()
        if !domScript.isEmpty {
            let script = WKUserScript(
                source: domScript,
                injectionTime: .atDocumentEnd,
                forMainFrameOnly: true,
                in: .defaultClient)
            controller.addUserScript(script)
        }
        controller.add(
            WeakImmersionMessageHandler(coordinator),
            contentWorld: .defaultClient,
            name: "vipiImmersion")

        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .nonPersistent()
        configuration.userContentController = controller
        configuration.defaultWebpagePreferences.allowsContentJavaScript = true

        let webView = WKWebView(frame: .zero, configuration: configuration)
        webView.navigationDelegate = coordinator
        webView.uiDelegate = coordinator
        webView.allowsBackForwardNavigationGestures = true
        proxy.webView = webView
        coordinator.observeWebView(webView)
        if let ruleList = ImmersionBrowserContentRules.cachedRuleList {
            controller.add(ruleList)
            coordinator.markContentRulesAttached()
            if loadInitialURL {
                webView.load(URLRequest(url: initialURL))
            }
        } else {
            coordinator.attachContentRulesAndLoad(
                webView: webView,
                initialURL: loadInitialURL ? initialURL : nil)
        }
        return webView
    }

    func makeUIView(context: Context) -> WKWebView {
        Self.makeConfiguredWebView(
            initialURL: initialURL,
            model: model,
            proxy: proxy,
            coordinator: context.coordinator
        )
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        proxy.webView = uiView
    }

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        coordinator.invalidate(webView: uiView)
    }

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate,
        WKUIDelegate, WKScriptMessageHandler
    {
        private let model: ImmersionBrowserModel
        private let proxy: ImmersionWebViewProxy
        private let openExternal: (URL) -> Void
        private var progressObservation: NSKeyValueObservation?
        private var backObservation: NSKeyValueObservation?
        private var titleObservation: NSKeyValueObservation?
        private var rulesLoadTask: Task<Void, Never>?
        private var rulesAttached = false
        private var invalidated = false

        init(
            model: ImmersionBrowserModel,
            proxy: ImmersionWebViewProxy,
            openExternal: @escaping (URL) -> Void
        ) {
            self.model = model
            self.proxy = proxy
            self.openExternal = openExternal
        }

        func markContentRulesAttached() {
            rulesAttached = true
        }

        func attachContentRulesAndLoad(
            webView: WKWebView,
            initialURL: URL?,
            ruleListLoader: @escaping @MainActor () async -> WKContentRuleList? = {
                await ImmersionBrowserContentRules.loadRuleList()
            }
        ) {
            rulesLoadTask?.cancel()
            rulesLoadTask = Task { @MainActor [weak self, weak webView] in
                let ruleList = await ruleListLoader()
                guard let self, let webView, !self.invalidated, !Task.isCancelled else { return }
                guard let ruleList else {
                    self.rulesAttached = false
                    self.model.handleLoadFailure()
                    return
                }
                webView.configuration.userContentController.add(ruleList)
                self.rulesAttached = true
                if let initialURL {
                    webView.load(URLRequest(url: initialURL))
                }
            }
        }

        func observeWebView(_ webView: WKWebView) {
            progressObservation = webView.observe(\.estimatedProgress, options: [.new]) { [weak self] view, _ in
                Task { @MainActor [weak self] in
                    self?.model.estimatedProgress = view.estimatedProgress
                }
            }
            backObservation = webView.observe(\.canGoBack, options: [.new]) { [weak self] view, _ in
                Task { @MainActor [weak self] in
                    self?.model.canGoBack = view.canGoBack
                }
            }
            titleObservation = webView.observe(\.title, options: [.new]) { [weak self] view, _ in
                Task { @MainActor [weak self] in
                    if let title = view.title, !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        self?.model.pageTitle = title
                    }
                }
            }
        }

        func invalidate(webView: WKWebView) {
            invalidated = true
            rulesLoadTask?.cancel()
            rulesLoadTask = nil
            progressObservation?.invalidate()
            progressObservation = nil
            backObservation?.invalidate()
            backObservation = nil
            titleObservation?.invalidate()
            titleObservation = nil
            if let destroyJson = ImmersionBrowserBridgeCodec.encodeDestroy() {
                proxy.evaluateReceive(destroyJson)
            }
            webView.stopLoading()
            webView.configuration.userContentController.removeScriptMessageHandler(
                forName: "vipiImmersion",
                contentWorld: .defaultClient)
            webView.configuration.userContentController.removeAllUserScripts()
            webView.navigationDelegate = nil
            webView.uiDelegate = nil
        }

        func handleScriptMessage(name: String, body: Any, isMainFrame: Bool) {
            guard isMainFrame,
                name == "vipiImmersion",
                let raw = body as? String,
                let decoded = ImmersionBrowserBridgeCodec.decodeInbound(raw)
            else { return }
            model.handleInbound(decoded) { [weak proxy] outboundJson in
                proxy?.evaluateReceive(outboundJson)
            }
        }

        func userContentController(
            _ userContentController: WKUserContentController,
            didReceive message: WKScriptMessage
        ) {
            handleScriptMessage(
                name: message.name,
                body: message.body,
                isMainFrame: message.frameInfo.isMainFrame
            )
        }

        func evaluateNavigationPolicy(
            url: URL?,
            navigationType: WKNavigationType,
            targetIsMainFrame: Bool?
        ) -> WKNavigationActionPolicy {
            guard let url else { return .cancel }
            if url.absoluteString == "about:blank" { return .allow }
            if ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url.absoluteString) {
                return .allow
            }
            if navigationType == .linkActivated,
                targetIsMainFrame ?? true,
                ["mailto", "tel"].contains(url.scheme?.lowercased() ?? "")
            {
                openExternal(url)
            }
            return .cancel
        }

        func webView(
            _ webView: WKWebView,
            decidePolicyFor navigationAction: WKNavigationAction
        ) async -> WKNavigationActionPolicy {
            evaluateNavigationPolicy(
                url: navigationAction.request.url,
                navigationType: navigationAction.navigationType,
                targetIsMainFrame: navigationAction.targetFrame?.isMainFrame
            )
        }

        func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
            model.handleNavigationStarted()
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            model.handlePageFinished(
                url: webView.url,
                title: webView.title,
                canGoBack: webView.canGoBack
            ) { [weak proxy] outboundJson in
                proxy?.evaluateReceive(outboundJson)
            }
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            if (error as NSError).code != NSURLErrorCancelled {
                model.handleLoadFailure()
            }
        }

        func webView(
            _ webView: WKWebView,
            didFailProvisionalNavigation navigation: WKNavigation!,
            withError error: Error
        ) {
            if (error as NSError).code != NSURLErrorCancelled {
                model.handleLoadFailure()
            }
        }

        func handleCreateWebView(
            in webView: WKWebView,
            url: URL?,
            navigationType: WKNavigationType,
            sourceIsMainFrame: Bool,
            targetFrameIsNil: Bool
        ) -> WKWebView? {
            if rulesAttached,
                targetFrameIsNil,
                navigationType == .linkActivated,
                sourceIsMainFrame,
                let url,
                ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url.absoluteString)
            {
                webView.load(URLRequest(url: url))
            }
            return nil
        }

        func webView(
            _ webView: WKWebView,
            createWebViewWith configuration: WKWebViewConfiguration,
            for navigationAction: WKNavigationAction,
            windowFeatures: WKWindowFeatures
        ) -> WKWebView? {
            handleCreateWebView(
                in: webView,
                url: navigationAction.request.url,
                navigationType: navigationAction.navigationType,
                sourceIsMainFrame: navigationAction.sourceFrame.isMainFrame,
                targetFrameIsNil: navigationAction.targetFrame == nil
            )
        }
    }
}
