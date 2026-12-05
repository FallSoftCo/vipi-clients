import SwiftUI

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
