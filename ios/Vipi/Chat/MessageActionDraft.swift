import SwiftUI
import os

extension ChatFeatures.Reply {
    static func quoting(id: UUID, sender: UUID, text: String, media: String? = nil) -> Self {
        let label: String
        switch media {
        case "photo": label = String(localized: "Photo")
        case "video": label = String(localized: "Video")
        case "voice": label = String(localized: "Voice message")
        default: label = text
        }
        let kind = media.flatMap { ["photo", "voice", "video"].contains($0) ? $0 : nil } ?? "text"
        return .init(message_id: id, sender_id: sender, kind: kind, excerpt: ChatFeatures.excerpt(label))
    }
}

/// Only used by a sender’s composer. Message rows can render a preview without
/// having any dependency on this request pipeline.
@MainActor @Observable final class MessageActionDraft {
    var reply: ChatFeatures.Reply?
    private(set) var preview: ChatFeatures.Preview?
    private(set) var detectedURL: URL?
    private(set) var loading = false
    private(set) var unavailable = false
    private var currentURL: URL?
    private var suppressed: URL?
    private(set) var latestText: String = ""
    private var task: Task<Void, Never>?
    private var detectionTask: Task<Void, Never>?
    private var detectionGeneration: Int = 0
    fileprivate let persistGeneration = OSAllocatedUnfairLock(initialState: 0)
    private let load: (URL) async throws -> ChatFeatures.Preview
    init(load: @escaping (URL) async throws -> ChatFeatures.Preview = SenderLinkPreview.load) { self.load = load }
    func composed(_ text: String) -> ChatFeatures? {
        ChatFeatures(reply: reply, link_preview: preview).validated(in: text)
    }
    func update(_ text: String, automatic: Bool, debounce: Duration = .milliseconds(160)) {
        latestText = text
        detectionGeneration &+= 1
        let gen = detectionGeneration
        detectionTask?.cancel()
        if text.isEmpty || text.utf8.count > 32768 {
            detectionTask = nil
            applyDetectedURL(nil, automatic: automatic)
            return
        }
        detectionTask = Task { @MainActor [weak self] in
            if debounce > .zero {
                do {
                    try await Task.sleep(for: debounce)
                } catch {
                    return
                }
            }
            guard let self, !Task.isCancelled, self.detectionGeneration == gen else { return }
            let url = await Task.detached(priority: .userInitiated) {
                ChatFeatures.Preview.firstURL(in: text)
            }.value
            guard !Task.isCancelled, self.detectionGeneration == gen else { return }
            self.detectionTask = nil
            self.applyDetectedURL(url, automatic: automatic)
        }
    }
    private func applyDetectedURL(_ url: URL?, automatic: Bool) {
        detectedURL = url
        if url != currentURL {
            task?.cancel()
            task = nil
            loading = false
            unavailable = false
            suppressed = nil
            if preview?.url != url?.absoluteString { preview = nil }
            currentURL = url
        }
        if automatic, let url, suppressed != url, preview == nil, !loading && !unavailable { fetch(url) }
    }
    func fetch(_ url: URL) {
        task?.cancel()
        currentURL = url
        loading = true
        unavailable = false
        suppressed = nil
        task = Task {
            do {
                let value = try await load(url)
                guard !Task.isCancelled, currentURL == url else { return }
                preview = value.validated(in: url.absoluteString)
                unavailable = preview == nil
            } catch {
                guard !Task.isCancelled, currentURL == url else { return }
                unavailable = true
            }
            loading = false
        }
    }
    func restoreSuppression(_ url: URL, matchingDetectedURL candidate: URL?) {
        guard candidate == url else { return }
        detectedURL = candidate
        currentURL = url
        suppressed = url
    }
    /// Applies an asynchronously loaded muted preview URL only if the live draft
    /// still matches `originalText` or currently detects that exact same URL.
    func applyLoadedSuppression(_ mutedURL: URL?, originalText: String, loadedDetectedURL: URL?) {
        guard let mutedURL else { return }
        let liveText = latestText.isEmpty ? originalText : latestText
        if liveText == originalText {
            restoreSuppression(mutedURL, matchingDetectedURL: loadedDetectedURL)
        } else if let liveDetected = ChatFeatures.Preview.firstURL(in: liveText), liveDetected == mutedURL {
            restoreSuppression(mutedURL, matchingDetectedURL: liveDetected)
        }
    }
    func persistFeatures(
        vault: MessageVault,
        conversation: String,
        vaultWork: VaultWorkRunner? = nil
    ) {
        let reply = self.reply
        let preview = self.preview
        let lock = persistGeneration
        let runner = vaultWork
        let runnerGen = runner?.currentGeneration
        let gen = lock.withLock { state -> Int in
            state &+= 1
            return state
        }
        Task.detached(priority: .userInitiated) {
            let write: @Sendable () -> Void = {
                guard lock.withLock({ $0 == gen }) else { return }
                try? vault.transaction {
                    guard lock.withLock({ $0 == gen }), vault.isHandleOpen else { throw CancellationError() }
                    if let runner, let runnerGen,
                        runner.isClosed || runner.currentGeneration != runnerGen
                    {
                        throw CancellationError()
                    }
                    if reply != nil || preview != nil {
                        let features = ChatFeatures(reply: reply, link_preview: preview)
                        try vault.put("compose-features", conversation, JSONEncoder().encode(features))
                    } else {
                        try vault.remove("compose-features", conversation)
                    }
                }
            }
            if let runner, let runnerGen {
                try? await runner.run(expectedGeneration: runnerGen) { write() }
            } else {
                write()
            }
        }
    }
    func removePreview() {
        task?.cancel()
        loading = false
        preview = nil
        suppressed = currentURL
        unavailable = false
    }
    func leave() {
        detectionGeneration &+= 1
        detectionTask?.cancel()
        detectionTask = nil
        task?.cancel()
        loading = false
    }
    func reset() {
        leave()
        detectedURL = nil
        currentURL = nil
        suppressed = nil
        preview = nil
        reply = nil
        unavailable = false
    }
    func hasContext(for _: String) -> Bool {
        reply != nil || preview != nil || detectedURL != nil
    }
    func restore(_ features: ChatFeatures?) {
        reply = features?.reply
        preview = features?.link_preview
    }
}

struct ReplyExcerptView: View {
    let author: String
    let excerpt: String
    var dominantLanguage: String? = nil
    @Environment(\.dynamicTypeSize) private var typeSize
    var body: some View {
        let direction = ImmersionBidi.baseWritingDirection(
            for: dominantLanguage, text: excerpt, preferDominantLanguage: dominantLanguage != nil)
        HStack(spacing: 8) {
            Capsule().fill(VipiDesign.focus).frame(width: 3)
            VStack(alignment: .leading, spacing: 2) {
                Text(author).font(.caption.weight(.semibold)).foregroundStyle(VipiDesign.focus)
                Text(excerpt)
                    .font(
                        ArabicTypography.dynamicFont(
                            textStyle: .subheadline, typeSize: typeSize, for: excerpt, language: dominantLanguage)
                    )
                    .lineSpacing(ArabicTypography.lineSpacing(base: 3, for: excerpt, language: dominantLanguage))
                    .lineLimit(2)
                    .environment(\.layoutDirection, direction == .rightToLeft ? .rightToLeft : .leftToRight)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .accessibilityElement(children: .combine)
    }
}

struct BubbleQuotedReplyCard: View {
    let author: String
    let excerpt: String
    var fill: Color = Color.primary.opacity(0.08)
    var dominantLanguage: String? = nil
    var body: some View {
        BubbleQuoteCardLayout {
            RoundedRectangle(cornerRadius: 9, style: .continuous).fill(fill)
            ReplyExcerptView(author: author, excerpt: excerpt, dominantLanguage: dominantLanguage)
        }
    }
}

struct EmbeddedLinkCard: View {
    let preview: ChatFeatures.Preview
    var showThumbnail = true
    @State private var decodedThumbnail: UIImage?
    @State private var decodedKey: String?
    private static let thumbnailMaxPixels = 160
    private var thumbnailKey: String? {
        guard showThumbnail, let data = preview.thumbnail_jpeg else { return nil }
        return DecodedImageCache.linkPreviewKey(
            url: preview.url, data: data, maxPixelSize: Self.thumbnailMaxPixels)
    }
    var body: some View {
        let currentKey = thumbnailKey
        let image = currentKey.flatMap { key in
            DecodedImageCache.shared.cachedImage(for: key) ?? (decodedKey == key ? decodedThumbnail : nil)
        }
        HStack(spacing: 10) {
            if showThumbnail, let image {
                Image(uiImage: image).resizable().scaledToFill().frame(width: 48, height: 48).clipShape(
                    RoundedRectangle(cornerRadius: 7)
                ).accessibilityHidden(true)
            }
            VStack(alignment: .leading, spacing: 3) {
                if !preview.title.isEmpty { Text(preview.title).font(.subheadline.weight(.semibold)).lineLimit(2) }
                if let host = URL(string: preview.url)?.host {
                    Text(host).font(.caption).lineLimit(1).truncationMode(.middle)
                }
            }
            Spacer(minLength: 0)
            if showThumbnail {
                Image(systemName: "arrow.up.right").font(.caption).accessibilityHidden(true)
            }
        }.padding(9).background(.primary.opacity(0.06), in: RoundedRectangle(cornerRadius: 10))
            .accessibilityElement(children: .combine)
            .task(id: currentKey) {
                guard showThumbnail, let data = preview.thumbnail_jpeg, let key = currentKey else {
                    decodedKey = nil
                    decodedThumbnail = nil
                    return
                }
                if let cached = DecodedImageCache.shared.cachedImage(for: key) {
                    decodedKey = key
                    decodedThumbnail = cached
                    return
                }
                let decoded = await DecodedImageCache.shared.decodeAndCache(
                    data: data, key: key, maxPixelSize: Self.thumbnailMaxPixels)
                guard !Task.isCancelled else { return }
                decodedKey = key
                decodedThumbnail = decoded
            }
    }
}

struct MessageComposerContext: View {
    let draft: MessageActionDraft
    let text: String
    let name: (UUID) -> String
    let vault: MessageVault?
    let conversation: String
    var vaultWork: VaultWorkRunner? = nil
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if let reply = draft.reply {
                HStack {
                    ReplyExcerptView(author: name(reply.sender_id), excerpt: reply.excerpt)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Button {
                        withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                            draft.reply = nil
                        }
                    } label: {
                        Image(systemName: "xmark")
                    }
                    .frame(minWidth: 44, minHeight: 44).accessibilityLabel("Cancel reply")
                }
                .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            }
            if let preview = draft.preview {
                HStack {
                    EmbeddedLinkCard(preview: preview)
                    Button {
                        if let url = draft.preview?.url, let vault {
                            let targetConversation = conversation
                            let runner = vaultWork
                            let generation = runner?.currentGeneration
                            Task.detached(priority: .userInitiated) {
                                let write: @Sendable () -> Void = {
                                    try? vault.transaction {
                                        if let runner, let generation,
                                            runner.isClosed || runner.currentGeneration != generation
                                        {
                                            throw CancellationError()
                                        }
                                        guard vault.isHandleOpen else { throw CancellationError() }
                                        try vault.put("compose-preview-muted", targetConversation, Data(url.utf8))
                                    }
                                }
                                if let runner, let generation {
                                    try? await runner.run(expectedGeneration: generation) { write() }
                                } else {
                                    write()
                                }
                            }
                        }
                        withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                            draft.removePreview()
                        }
                    } label: {
                        Image(systemName: "xmark")
                    }
                    .frame(minWidth: 44, minHeight: 44).accessibilityLabel("Remove preview")
                }
                .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            } else if let url = draft.detectedURL {
                HStack {
                    Button {
                        draft.fetch(url)
                    } label: {
                        Label("Add preview", systemImage: "link")
                    }
                    .frame(minHeight: 44).disabled(draft.loading)
                    if draft.loading { ProgressView().accessibilityLabel("Loading preview") }
                    if draft.unavailable { Text("Preview unavailable").font(.footnote) }
                }
            }
        }.padding(.horizontal, 12)
    }
    nonisolated static func saved(_ vault: MessageVault?, conversation: String) -> ChatFeatures? {
        guard let vault else { return nil }
        return try? vault.readTransaction {
            try vault.get("compose-features", conversation).map {
                try JSONDecoder().decode(ChatFeatures.self, from: $0)
            }
        }
    }
    static func savedAsync(_ vault: MessageVault?, conversation: String) async -> ChatFeatures? {
        guard let vault else { return nil }
        return await Task.detached(priority: .userInitiated) {
            saved(vault, conversation: conversation)
        }.value
    }
}

/// Observes draft text and persisted composer metadata even when no preview or quote card is rendered.
struct MessageComposerDraftObserver: ViewModifier {
    let draft: MessageActionDraft
    let text: String
    let vault: MessageVault?
    let conversation: String
    var vaultWork: VaultWorkRunner? = nil
    @State private var automatic = false
    func body(content: Content) -> some View {
        content
            .task(id: vault?.account) {
                guard let vault else { return }
                let targetConversation = conversation
                let currentText = text
                let runner = vaultWork
                let generation = runner?.currentGeneration
                let loaded: (mutedURL: URL?, detectedURL: URL?, automatic: Bool)
                let readBlock: @Sendable () -> (mutedURL: URL?, detectedURL: URL?, automatic: Bool) = {
                    let values = try? vault.readTransaction {
                        let mutedData = try vault.get("compose-preview-muted", targetConversation)
                        let auto = try vault.get("privacy", "automatic-link-previews") == Data([1])
                        return (mutedData, auto)
                    }
                    let mutedURL = values?.0.flatMap { URL(string: String(decoding: $0, as: UTF8.self)) }
                    let detected = mutedURL == nil ? nil : ChatFeatures.Preview.firstURL(in: currentText)
                    return (mutedURL, detected, values?.1 == true)
                }
                if let runner, let generation {
                    loaded =
                        (try? await runner.run(expectedGeneration: generation) { readBlock() })
                        ?? (nil, nil, false)
                } else {
                    loaded = await Task.detached(priority: .userInitiated) { readBlock() }.value
                }
                guard !Task.isCancelled else { return }
                let liveText = draft.latestText.isEmpty ? currentText : draft.latestText
                draft.applyLoadedSuppression(
                    loaded.mutedURL, originalText: currentText, loadedDetectedURL: loaded.detectedURL)
                automatic = loaded.automatic
                draft.update(liveText, automatic: automatic)
            }
            .onChange(of: text, initial: true) { _, value in draft.update(value, automatic: automatic) }
            .onChange(of: automatic) { _, value in draft.update(text, automatic: value) }
            .onChange(of: draft.reply) { _, _ in persist() }
            .onChange(of: draft.preview) { _, _ in persist() }
            .onDisappear { draft.leave() }
    }
    private func persist() {
        guard let vault else { return }
        draft.persistFeatures(vault: vault, conversation: conversation, vaultWork: vaultWork)
    }
}
