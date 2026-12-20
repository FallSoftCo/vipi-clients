import SwiftUI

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
    private(set) var loading = false
    private(set) var unavailable = false
    private var currentURL: URL?
    private var suppressed: URL?
    private var task: Task<Void, Never>?
    private let load: (URL) async throws -> ChatFeatures.Preview
    init(load: @escaping (URL) async throws -> ChatFeatures.Preview = SenderLinkPreview.load) { self.load = load }
    func composed(_ text: String) -> ChatFeatures? {
        ChatFeatures(reply: reply, link_preview: preview).validated(in: text)
    }
    func update(_ text: String, automatic: Bool) {
        let url = ChatFeatures.Preview.firstURL(in: text)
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
    func restoreSuppression(_ url: URL, text: String) {
        guard ChatFeatures.Preview.firstURL(in: text) == url else { return }
        currentURL = url
        suppressed = url
    }
    func removePreview() {
        task?.cancel()
        loading = false
        preview = nil
        suppressed = currentURL
        unavailable = false
    }
    func leave() {
        task?.cancel()
        loading = false
    }
    func reset() {
        leave()
        currentURL = nil
        suppressed = nil
        preview = nil
        reply = nil
        unavailable = false
    }
    func hasContext(for text: String) -> Bool {
        reply != nil || preview != nil || ChatFeatures.Preview.firstURL(in: text) != nil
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
    var body: some View {
        HStack(spacing: 10) {
            if showThumbnail, let data = preview.thumbnail_jpeg, let image = UIImage(data: data) {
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
    }
}

struct MessageComposerContext: View {
    let draft: MessageActionDraft
    let text: String
    let name: (UUID) -> String
    let vault: MessageVault?
    let conversation: String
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
                            try? vault.transaction {
                                try vault.put("compose-preview-muted", conversation, Data(url.utf8))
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
            } else if let url = ChatFeatures.Preview.firstURL(in: text) {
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
    static func saved(_ vault: MessageVault?, conversation: String) -> ChatFeatures? {
        guard let vault else { return nil }
        return try? vault.transaction {
            try vault.get("compose-features", conversation).map {
                try JSONDecoder().decode(ChatFeatures.self, from: $0)
            }
        }
    }
}

/// Observes draft text and persisted composer metadata even when no preview or quote card is rendered.
struct MessageComposerDraftObserver: ViewModifier {
    let draft: MessageActionDraft
    let text: String
    let vault: MessageVault?
    let conversation: String
    @State private var automatic = false
    func body(content: Content) -> some View {
        content
            .task(id: vault?.account) {
                guard let vault else { return }
                if let data = try? vault.transaction({ try vault.get("compose-preview-muted", conversation) }),
                    let url = URL(string: String(decoding: data, as: UTF8.self))
                {
                    draft.restoreSuppression(url, text: text)
                }
                automatic =
                    (try? vault.transaction { try vault.get("privacy", "automatic-link-previews") == Data([1]) })
                    == true
                draft.update(text, automatic: automatic)
            }
            .onChange(of: text, initial: true) { _, value in draft.update(value, automatic: automatic) }
            .onChange(of: automatic) { _, value in draft.update(text, automatic: value) }
            .onChange(of: draft.reply) { _, _ in persist() }
            .onChange(of: draft.preview) { _, _ in persist() }
            .onDisappear { draft.leave() }
    }
    private func persist() {
        guard let vault else { return }
        try? vault.transaction {
            if draft.reply != nil || draft.preview != nil {
                let features = ChatFeatures(reply: draft.reply, link_preview: draft.preview)
                try vault.put("compose-features", conversation, JSONEncoder().encode(features))
            } else {
                try vault.remove("compose-features", conversation)
            }
        }
    }
}
