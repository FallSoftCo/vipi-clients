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
    var body: some View {
        HStack(spacing: 8) {
            Capsule().fill(VipiDesign.focus).frame(width: 3)
            VStack(alignment: .leading, spacing: 2) {
                Text(author).font(.caption.weight(.semibold)).foregroundStyle(VipiDesign.focus)
                Text(excerpt).font(.subheadline).lineLimit(2)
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
    var body: some View {
        BubbleQuoteCardLayout {
            RoundedRectangle(cornerRadius: 9, style: .continuous).fill(fill)
            ReplyExcerptView(author: author, excerpt: excerpt)
        }
    }
}

struct EmbeddedLinkCard: View {
    let preview: ChatFeatures.Preview
    var body: some View {
        HStack(spacing: 10) {
            if let data = preview.thumbnail_jpeg, let image = UIImage(data: data) {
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
            Image(systemName: "arrow.up.right").font(.caption).accessibilityHidden(true)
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
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if let reply = draft.reply {
                HStack {
                    ReplyExcerptView(author: name(reply.sender_id), excerpt: reply.excerpt)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Button {
                        draft.reply = nil
                    } label: {
                        Image(systemName: "xmark")
                    }
                    .frame(minWidth: 44, minHeight: 44).accessibilityLabel("Cancel reply")
                }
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
                        draft.removePreview()
                    } label: {
                        Image(systemName: "xmark")
                    }
                    .frame(minWidth: 44, minHeight: 44).accessibilityLabel("Remove preview")
                }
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

struct MessageActionTarget: Identifiable, Equatable {
    let id: UUID
    let sender: UUID
    let quote: ChatFeatures.Reply
}

@MainActor @Observable final class MessageOverlayRegistry {
    struct Entry {
        let target: MessageActionTarget
        let outgoing: Bool
        let copyText: String?
        let entries: [MessageReactions.Entry]
        let allowReaction: Bool
        let mine: String?
        let reply: () -> Void
        let react: (String?) async throws -> Void
        let onReport: (() -> Void)?
    }
    var items: [UUID: Entry] = [:]
}

struct AppliedReactionsBadge: View {
    let targetID: UUID
    let account: UUID
    let entries: [MessageReactions.Entry]
    let allowReaction: Bool
    let name: (UUID) -> String
    let onOpenBar: () -> Void
    @State private var showingPeople = false

    private var active: [MessageReactions.Entry] { entries.filter { $0.emoji != nil } }

    var body: some View {
        if !active.isEmpty {
            Button {
                showingPeople = true
            } label: {
                HStack(spacing: 3) {
                    Text(Array(Set(active.compactMap(\.emoji))).sorted().prefix(3).joined())
                    if active.count > 1 {
                        Text(active.count.formatted()).monospacedDigit()
                    }
                }
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 7)
                .padding(.vertical, 3)
                .background(.regularMaterial, in: Capsule())
                .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                .shadow(color: .black.opacity(0.10), radius: 4, y: 1)
                .contentShape(Rectangle().inset(by: -6))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Reactions")
            .accessibilityValue(active.count.formatted())
            .sheet(isPresented: $showingPeople) {
                NavigationStack {
                    List {
                        ForEach(active.sorted { $0.actor.uuidString < $1.actor.uuidString }, id: \.actor) { entry in
                            HStack {
                                Text(name(entry.actor))
                                Spacer()
                                Text(entry.emoji ?? "")
                            }
                        }
                        if allowReaction {
                            Button("Change reaction") {
                                showingPeople = false
                                onOpenBar()
                            }
                        }
                    }.navigationTitle("Reactions").toolbar { Button("Done") { showingPeople = false } }
                }.presentationDetents([.medium, .large])
            }
        }
    }
}

struct MessageActionFooter<Metadata: View>: View {
    let target: MessageActionTarget
    let account: UUID
    let entries: [MessageReactions.Entry]
    let allowReaction: Bool
    let metadataLabel: String
    let name: (UUID) -> String
    var outgoing: Bool = false
    var copyText: String? = nil
    var onReport: (() -> Void)? = nil
    var overlayRegistry: MessageOverlayRegistry? = nil
    let reply: () -> Void
    let react: (String?) async throws -> Void
    @Binding var selected: UUID?
    @ViewBuilder let metadata: () -> Metadata
    private var active: [MessageReactions.Entry] { entries.filter { $0.emoji != nil } }
    private var mine: String? { active.first { $0.actor == account }?.emoji }

    private func registerEntry() {
        overlayRegistry?.items[target.id] = .init(
            target: target, outgoing: outgoing, copyText: copyText, entries: entries,
            allowReaction: allowReaction, mine: mine, reply: reply, react: react, onReport: onReport)
    }

    var body: some View {
        metadata()
            .onAppear { registerEntry() }
            .onChange(of: entries.count) { _, _ in registerEntry() }
            .onChange(of: allowReaction) { _, _ in registerEntry() }
            .onChange(of: selected) { _, value in if value == target.id { registerEntry() } }
    }
}

struct WhatsAppMessageOverlayHost: View {
    @Binding var selected: UUID?
    let registry: MessageOverlayRegistry
    let reading: ChatReadingState
    @State private var more = false
    @State private var input = ""
    @State private var busy = false
    @State private var error: String?
    @State private var pillSize = CGSize(width: 280, height: 52)
    private let choices = ["👍", "❤️", "😂", "😮", "😢", "🙏"]

    var body: some View {
        Group {
            if let id = selected, let entry = registry.items[id], entry.allowReaction {
                GeometryReader { screen in
                    let screenFrame = screen.frame(in: .global)
                    let bubble =
                        reading.bubbleActionFrame(for: id)
                        ?? CGRect(
                            x: screenFrame.midX - 110, y: screenFrame.midY - 30, width: 220, height: 60)
                    let localLeft = bubble.minX - screenFrame.minX
                    let localRight = bubble.maxX - screenFrame.minX
                    let localTop = bubble.minY - screenFrame.minY
                    let localBottom = bubble.maxY - screenFrame.minY
                    let width = max(screenFrame.width, 1)
                    let height = max(screenFrame.height, 1)
                    let margin: CGFloat = 12
                    let gap: CGFloat = 8

                    let pillX =
                        entry.outgoing
                        ? max(margin, min(localRight - pillSize.width, width - pillSize.width - margin))
                        : max(margin, min(localLeft, width - pillSize.width - margin))
                    let desiredAboveY = localTop - pillSize.height - gap
                    let fallbackBelowY = min(localBottom + gap, height - pillSize.height - margin)
                    let pillY = desiredAboveY >= margin ? desiredAboveY : max(margin, fallbackBelowY)

                    Color.clear
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .contentShape(Rectangle())
                        .onTapGesture { dismiss() }

                    VStack(alignment: entry.outgoing ? .trailing : .leading, spacing: 8) {
                        HStack(spacing: 2) {
                            ForEach(choices, id: \.self) { emoji in
                                Button {
                                    apply(emoji, entry: entry)
                                } label: {
                                    Text(emoji)
                                        .font(.title2)
                                        .frame(width: 40, height: 40)
                                        .background(
                                            emoji == entry.mine ? Color.primary.opacity(0.14) : .clear,
                                            in: Circle())
                                }
                                .buttonStyle(.plain)
                                .disabled(busy)
                            }
                            Button {
                                more.toggle()
                            } label: {
                                Image(systemName: "plus")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.secondary)
                                    .frame(width: 34, height: 34)
                                    .background(Color.primary.opacity(0.08), in: Circle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("More reactions")
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 6)
                        .background(.regularMaterial, in: Capsule())
                        .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                        .shadow(color: .black.opacity(0.14), radius: 12, y: 4)

                        if more {
                            HStack(spacing: 8) {
                                ReactionEmojiField(text: $input).frame(width: 150, height: 38)
                                Button("Use emoji") { apply(input, entry: entry) }
                                    .buttonStyle(.borderedProminent)
                                    .disabled(!valid(input, target: entry.target) || busy)
                            }
                            .padding(10)
                            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 14))
                            .overlay(
                                RoundedRectangle(cornerRadius: 14).strokeBorder(
                                    VipiDesign.bubbleBorder, lineWidth: 0.75)
                            )
                            .shadow(color: .black.opacity(0.12), radius: 10, y: 4)
                        }
                    }
                    .onGeometryChange(for: CGRect.self) {
                        $0.frame(in: .global)
                    } action: { frame in
                        pillSize = frame.size
                        reading.setOverlayInteractiveFrame("pill", frame: frame)
                    }
                    .offset(x: pillX, y: pillY)
                    .background {
                        OverlayOutsideTapDismiss(reading: reading) { dismiss() }
                    }
                }
                .onAppear {
                    reading.onOverlayDismiss = { dismiss() }
                }
                .onDisappear {
                    reading.onOverlayDismiss = nil
                    reading.clearOverlayInteractiveFrames()
                    more = false
                    input = ""
                }
            }
        }
        .onChange(of: selected) { _, newValue in
            if let newValue, registry.items[newValue]?.allowReaction != true {
                dismiss()
            }
        }
        .alert(
            "Couldn’t add this reaction",
            isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })
        ) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(error ?? "")
        }
    }

    private func dismiss() {
        selected = nil
        reading.markOverlayDismissed()
        reading.onOverlayDismiss = nil
        reading.clearOverlayInteractiveFrames()
    }

    private func valid(_ value: String, target: MessageActionTarget) -> Bool {
        ChatFeatures.Reaction(message_id: target.id, target_sender_id: target.sender, sequence: 1, emoji: value).valid
    }

    private func apply(_ value: String, entry: MessageOverlayRegistry.Entry) {
        guard !busy, valid(value, target: entry.target) else { return }
        busy = true
        Task {
            defer { busy = false }
            do {
                try await entry.react(value == entry.mine ? nil : value)
                dismiss()
            } catch {
                self.error = ChatSession.explanation(error)
                dismiss()
            }
        }
    }
}

private func dampedSwipeTranslation(_ raw: CGFloat, outgoing: Bool) -> CGFloat {
    let valid = outgoing ? min(0, raw) : max(0, raw)
    let magnitude = abs(valid)
    guard magnitude > 0 else { return 0 }
    let resistanceStart: CGFloat = 44
    let maxTravel: CGFloat = 76
    let damped = magnitude <= resistanceStart ? magnitude : resistanceStart + (magnitude - resistanceStart) * 0.35
    let clamped = min(maxTravel, damped)
    return outgoing ? -clamped : clamped
}

struct MessagePan: UIGestureRecognizerRepresentable {
    let outgoing: Bool
    let rtl: Bool
    let changed: (CGFloat) -> Void
    let finish: (Bool) -> Void
    func makeCoordinator(converter: CoordinateSpaceConverter) -> Delegate { Delegate(outgoing: outgoing, rtl: rtl) }
    final class Pan: UIPanGestureRecognizer {
        var startedAt: TimeInterval = 0
        var startWindowX: CGFloat = .greatestFiniteMagnitude
        var windowWidth: CGFloat = 0
        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            startedAt = ProcessInfo.processInfo.systemUptime
            if let touch = touches.first, let window = view?.window {
                startWindowX = touch.location(in: window).x
                windowWidth = window.bounds.width
            } else {
                startWindowX = .greatestFiniteMagnitude
                windowWidth = 0
            }
            super.touchesBegan(touches, with: event)
        }
        func isInBackEdge(rtl: Bool) -> Bool {
            let backEdgeMargin: CGFloat = 20
            let originX: CGFloat
            let width: CGFloat
            if startWindowX.isFinite, startWindowX < .greatestFiniteMagnitude {
                originX = startWindowX
                width = windowWidth
            } else if let window = view?.window {
                originX = location(in: window).x
                width = window.bounds.width
            } else {
                return false
            }
            return rtl ? (width > 0 && originX >= width - backEdgeMargin) : (originX <= backEdgeMargin)
        }
    }
    final class Delegate: NSObject, UIGestureRecognizerDelegate {
        var outgoing: Bool
        var rtl: Bool
        init(outgoing: Bool, rtl: Bool) {
            self.outgoing = outgoing
            self.rtl = rtl
        }
        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? Pan, let view = pan.view,
                ProcessInfo.processInfo.systemUptime - pan.startedAt < 0.35
            else { return false }
            if pan.isInBackEdge(rtl: rtl) { return false }
            let velocity = pan.velocity(in: view)
            let logicalVx = rtl ? -velocity.x : velocity.x
            let validDirection = outgoing ? (logicalVx < 0) : (logicalVx > 0)
            guard validDirection else { return false }
            return abs(velocity.x) > 1.4 * abs(velocity.y)
        }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool { false }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRequireFailureOf otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool { false }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldBeRequiredToFailBy otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            guard let pan = gestureRecognizer as? Pan, !pan.isInBackEdge(rtl: rtl) else { return false }
            if otherGestureRecognizer is UIScreenEdgePanGestureRecognizer { return true }
            let className = NSStringFromClass(type(of: otherGestureRecognizer))
            return className.contains("ScreenEdge") || className.contains("EdgePan")
                || className.contains("Navigation") || className.contains("Parallax")
                || className.contains("ContentPop")
        }
    }
    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = Pan()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        pan.cancelsTouchesInView = false
        return pan
    }
    func updateUIGestureRecognizer(_ recognizer: UIPanGestureRecognizer, context: Context) {
        context.coordinator.outgoing = outgoing
        context.coordinator.rtl = rtl
    }
    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let p = pan.translation(in: pan.view)
        let logicalDx = rtl ? -p.x : p.x
        let validDx = outgoing ? min(0, logicalDx) : max(0, logicalDx)
        switch pan.state {
        case .began, .changed:
            changed(abs(p.y) * 1.8 < abs(validDx) ? dampedSwipeTranslation(validDx, outgoing: outgoing) : 0)
        case .ended:
            finish(abs(validDx) >= 56 && abs(p.y) * 1.8 < abs(validDx))
        case .cancelled, .failed:
            finish(false)
        default: break
        }
    }
}
struct MessageSwipeActions: ViewModifier {
    let outgoing: Bool
    let reply: () -> Void
    let actions: () -> Void
    @Environment(\.layoutDirection) private var direction
    @State private var offset: CGFloat = 0
    @State private var armed = false
    private let threshold: CGFloat = 56
    func body(content: Content) -> some View {
        let rtl = direction == .rightToLeft
        let visualOffset = rtl ? -offset : offset
        let progress = min(1, abs(offset) / threshold)
        ZStack(alignment: outgoing ? .trailing : .leading) {
            if abs(offset) > 4 {
                Image(systemName: "arrowshape.turn.up.left.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(armed ? VipiDesign.onHighlight : VipiDesign.secondary)
                    .frame(width: 34, height: 34)
                    .background(
                        armed ? VipiDesign.highlight : VipiDesign.subdued,
                        in: Circle()
                    )
                    .scaleEffect(max(0.55, progress) * (armed ? 1.12 : 1.0))
                    .opacity(Double(min(1, progress * 1.35)))
                    .padding(.horizontal, 10)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
            content
                .offset(x: visualOffset)
        }
        .contentShape(Rectangle())
        .gesture(
            MessagePan(
                outgoing: outgoing, rtl: rtl,
                changed: { value in
                    offset = value
                    let crossed = abs(value) >= threshold
                    if crossed && !armed {
                        armed = true
                        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    } else if !crossed && armed && abs(value) < threshold - 12 {
                        armed = false
                    }
                },
                finish: { shouldReply in
                    let trigger = shouldReply || armed
                    withAnimation(.interactiveSpring(response: 0.28, dampingFraction: 0.8)) {
                        offset = 0
                        armed = false
                    }
                    if trigger { reply() }
                })
        )
        .accessibilityAction(named: "Reply", reply)
        .accessibilityAction(named: "React", actions)
    }
}

/// Request the user's installed system emoji keyboard and retain their normal
/// keyboard switcher for dictation, hardware input, and accessibility.
private struct ReactionEmojiField: UIViewRepresentable {
    @Binding var text: String
    final class Field: UITextField {
        override var textInputContextIdentifier: String? { "vipi.reaction" }
        override var textInputMode: UITextInputMode? {
            UITextInputMode.activeInputModes.first { $0.primaryLanguage == "emoji" } ?? super.textInputMode
        }
    }
    final class Coordinator: NSObject {
        var owner: ReactionEmojiField
        init(_ owner: ReactionEmojiField) { self.owner = owner }
        @objc func changed(_ input: UITextField) { owner.text = input.text ?? "" }
    }
    func makeCoordinator() -> Coordinator { Coordinator(self) }
    func makeUIView(context: Context) -> Field {
        let field = Field()
        field.placeholder = String(localized: "Emoji")
        field.accessibilityLabel = field.placeholder
        field.font = .preferredFont(forTextStyle: .body)
        field.adjustsFontForContentSizeCategory = true
        field.borderStyle = .roundedRect
        field.addTarget(context.coordinator, action: #selector(Coordinator.changed(_:)), for: .editingChanged)
        DispatchQueue.main.async { [weak field] in field?.becomeFirstResponder() }
        return field
    }
    func updateUIView(_ view: Field, context: Context) {
        context.coordinator.owner = self
        if view.text != text { view.text = text }
    }
}

private struct OverlayOutsideTapDismiss: UIViewRepresentable {
    let reading: ChatReadingState
    let onDismiss: () -> Void
    func makeUIView(context: Context) -> Capture { Capture(reading: reading, onDismiss: onDismiss) }
    func updateUIView(_ view: Capture, context: Context) {
        view.reading = reading
        view.onDismiss = onDismiss
    }
    static func dismantleUIView(_ view: Capture, coordinator: ()) { view.detach() }
    @MainActor final class Capture: UIView, UIGestureRecognizerDelegate {
        var reading: ChatReadingState
        var onDismiss: () -> Void
        private weak var installedWindow: UIWindow?
        private lazy var tap = UITapGestureRecognizer(target: self, action: #selector(tapped(_:)))
        init(reading: ChatReadingState, onDismiss: @escaping () -> Void) {
            self.reading = reading
            self.onDismiss = onDismiss
            super.init(frame: .zero)
            isUserInteractionEnabled = false
        }
        required init?(coder: NSCoder) { fatalError("Not a storyboard view") }
        override func didMoveToWindow() {
            super.didMoveToWindow()
            detach()
            guard let window else { return }
            tap.delegate = self
            tap.cancelsTouchesInView = false
            window.addGestureRecognizer(tap)
            installedWindow = window
        }
        func detach() {
            installedWindow?.removeGestureRecognizer(tap)
            installedWindow = nil
        }
        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard let window else { return false }
            let point = touch.location(in: window)
            return reading.isActionOverlayOpen && !reading.pointInOverlayControls(point)
        }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer
        ) -> Bool { true }
        @objc private func tapped(_ gesture: UITapGestureRecognizer) {
            guard gesture.state == .ended, let window else { return }
            let point = gesture.location(in: window)
            if reading.isActionOverlayOpen && !reading.pointInOverlayControls(point) {
                onDismiss()
            }
        }
    }
}

/// Disables iOS 26 full-content swipe-to-pop inside conversations so horizontal
/// drag-to-reply on incoming bubbles doesn't back out of the chat, while
/// keeping the leading screen-edge back gesture active.
struct ChatNavigationPopGuard: UIViewRepresentable {
    func makeUIView(context: Context) -> GuardView { GuardView() }
    func updateUIView(_ uiView: GuardView, context: Context) { uiView.attachIfNeeded() }
    static func dismantleUIView(_ uiView: GuardView, coordinator: ()) { uiView.restore() }

    @MainActor final class GuardView: UIView {
        private weak var guardedNav: UINavigationController?
        private var previousContentPopEnabled: Bool?

        init() {
            super.init(frame: .zero)
            isUserInteractionEnabled = false
        }

        required init?(coder: NSCoder) { fatalError("Not a storyboard view") }

        override func didMoveToSuperview() {
            super.didMoveToSuperview()
            attachIfNeeded()
        }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            attachIfNeeded()
            if window != nil && guardedNav == nil {
                DispatchQueue.main.async { [weak self] in self?.attachIfNeeded() }
            }
        }

        override func layoutSubviews() {
            super.layoutSubviews()
            attachIfNeeded()
        }

        func attachIfNeeded() {
            guard window != nil else { return }
            guard let nav = findNavigationController() else { return }
            #if compiler(>=6.2)
            if #available(iOS 26.0, *), let recognizer = nav.interactiveContentPopGestureRecognizer {
                if guardedNav !== nav {
                    restore()
                    guardedNav = nav
                    previousContentPopEnabled = recognizer.isEnabled
                }
                if recognizer.isEnabled { recognizer.isEnabled = false }
            }
            #endif
        }

        func restore() {
            #if compiler(>=6.2)
            if #available(iOS 26.0, *), let nav = guardedNav, let previous = previousContentPopEnabled {
                nav.interactiveContentPopGestureRecognizer?.isEnabled = previous
            }
            #endif
            guardedNav = nil
            previousContentPopEnabled = nil
        }

        private func findNavigationController() -> UINavigationController? {
            var responder: UIResponder? = self
            while let current = responder {
                if let nav = current as? UINavigationController { return nav }
                if let vc = current as? UIViewController, let nav = vc.navigationController { return nav }
                responder = current.next
            }
            return nil
        }
    }
}
