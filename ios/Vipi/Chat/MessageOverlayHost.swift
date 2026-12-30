import SwiftUI
import VipiCore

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
        var isSaved: Bool = false
        var onToggleSave: (() -> Void)? = nil
        var onRemind: ((MessageReminderPreset) -> Void)? = nil
        var onPinDecision: (() -> Void)? = nil
        var onGrammar: (() -> Void)? = nil

        var hasSecondaryActions: Bool {
            onToggleSave != nil || onRemind != nil || onPinDecision != nil || onGrammar != nil
        }

        var canOpenOverlay: Bool {
            allowReaction || hasSecondaryActions
        }
    }
    var items: [UUID: Entry] = [:]
    var inlineGrammarMessageID: UUID? = nil
    var grammarSheet: GrammarSheetTarget? = nil
}

struct AppliedReactionsBadge: View {
    let targetID: UUID
    let account: UUID
    let entries: [MessageReactions.Entry]
    let allowReaction: Bool
    let name: (UUID) -> String
    let onOpenBar: () -> Void
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var showingPeople = false
    @State private var lastCounts: [ReactionGlyphKind: Int]? = nil
    @State private var glyphTriggers: [ReactionGlyphKind: Int] = [:]

    private var active: [MessageReactions.Entry] { entries.filter { $0.emoji != nil } }
    private var activeEmojis: [String] { active.compactMap(\.emoji) }
    private var badgeKinds: [ReactionGlyphKind] { ReactionGlyphKind.badgeKinds(for: activeEmojis, limit: 3) }
    private var currentCounts: [ReactionGlyphKind: Int] { ReactionGlyphKind.groupedCounts(for: activeEmojis) }
    private var accessibilitySummary: String {
        let distinct = Array(Set(activeEmojis.map(ReactionGlyphKind.resolve)))
            .sorted { $0.canonicalEmoji < $1.canonicalEmoji }
            .map(\.canonicalEmoji)
        let countText = active.count.formatted()
        guard !distinct.isEmpty else { return countText }
        return "\(countText), \(distinct.joined(separator: " "))"
    }

    var body: some View {
        if !active.isEmpty {
            Button {
                showingPeople = true
            } label: {
                HStack(spacing: 3) {
                    HStack(spacing: badgeKinds.count > 1 ? 1 : 0) {
                        ForEach(badgeKinds, id: \.self) { kind in
                            AnimatedReactionGlyph(
                                kind: kind,
                                size: 17,
                                trigger: glyphTriggers[kind, default: 0]
                            )
                        }
                    }
                    if active.count > 1 {
                        Text(active.count.formatted())
                            .monospacedDigit()
                            .contentTransition(.numericText(value: Double(active.count)))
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
            .buttonStyle(VipiPressStyle())
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.bouncyMicro, value: active.count)
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.bouncyMicro, value: badgeKinds)
            .onAppear {
                // Seed baseline without firing animations so scrolling never triggers spurious bursts.
                if lastCounts == nil {
                    lastCounts = currentCounts
                }
            }
            .onChange(of: currentCounts) { _, updated in
                let previous = lastCounts ?? updated
                for (kind, count) in updated where count > previous[kind, default: 0] {
                    glyphTriggers[kind, default: 0] += 1
                }
                lastCounts = updated
            }
            .accessibilityLabel("Reactions")
            .accessibilityValue(accessibilitySummary)
            .sheet(isPresented: $showingPeople) {
                NavigationStack {
                    List {
                        ForEach(active.sorted { $0.actor.uuidString < $1.actor.uuidString }, id: \.actor) { entry in
                            HStack {
                                Text(name(entry.actor))
                                Spacer()
                                if let emoji = entry.emoji {
                                    AnimatedReactionGlyph(emoji: emoji, size: 22)
                                }
                            }
                            .accessibilityElement(children: .combine)
                            .accessibilityLabel(
                                entry.emoji.map { "\(name(entry.actor)), \($0)" } ?? name(entry.actor)
                            )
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
    var isSaved: Bool = false
    var onToggleSave: (() -> Void)? = nil
    var onRemind: ((MessageReminderPreset) -> Void)? = nil
    var onPinDecision: (() -> Void)? = nil
    var onGrammar: (() -> Void)? = nil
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
            allowReaction: allowReaction, mine: mine, reply: reply, react: react, onReport: onReport,
            isSaved: isSaved, onToggleSave: onToggleSave, onRemind: onRemind,
            onPinDecision: onPinDecision, onGrammar: onGrammar)
    }

    var body: some View {
        metadata()
            .onAppear { registerEntry() }
            .onChange(of: entries.count) { _, _ in registerEntry() }
            .onChange(of: allowReaction) { _, _ in registerEntry() }
            .onChange(of: isSaved) { _, _ in registerEntry() }
            .onChange(of: selected) { _, value in if value == target.id { registerEntry() } }
    }
}

struct WhatsAppMessageOverlayHost: View {
    @Binding var selected: UUID?
    let registry: MessageOverlayRegistry
    let reading: ChatReadingState
    var onOverlayOpened: (() -> Void)? = nil
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @State private var emojiRevealed = Array(repeating: false, count: ReactionGlyphKind.quickChoices.count)
    @State private var choiceTriggers = Array(repeating: 0, count: ReactionGlyphKind.quickChoices.count)
    @State private var extendedTriggers = Array(repeating: 0, count: ReactionGlyphKind.extendedChoices.count)
    @State private var pulsedEmoji: String?
    @State private var reactionPickCount = 0
    @State private var staggerTask: Task<Void, Never>?
    @State private var more = false
    @State private var input = ""
    @State private var busy = false
    @State private var error: String?
    @State private var pillSize = CGSize(width: 332, height: 56)
    @State private var previewSize = CGSize(width: 240, height: 54)
    @State private var actionsSize = CGSize(width: 220, height: 140)
    private let choices = ReactionGlyphKind.quickChoices
    private let extendedChoices = ReactionGlyphKind.extendedChoices

    var body: some View {
        let activeEntry: MessageOverlayRegistry.Entry? = selected.flatMap { id in
            guard let entry = registry.items[id], entry.canOpenOverlay else { return nil }
            return entry
        }
        GeometryReader { screen in
            ZStack(alignment: .topLeading) {
                if let entry = activeEntry {
                    let id = entry.target.id
                    let screenFrame = screen.frame(in: .global)
                    let bubble =
                        reading.bubbleActionFrame(for: id)
                        ?? CGRect(
                            x: screenFrame.midX - 110, y: screenFrame.midY - 30, width: 220, height: 60)
                    let localLeft = bubble.minX - screenFrame.minX
                    let localRight = bubble.maxX - screenFrame.minX
                    let localTop = bubble.minY - screenFrame.minY
                    let width = max(screenFrame.width, 1)
                    let height = max(screenFrame.height, 1)
                    let margin: CGFloat = 12
                    let gap: CGFloat = 10

                    let previewText: String = {
                        let raw = entry.copyText?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                        return raw.isEmpty ? entry.target.quote.excerpt : raw
                    }()
                    let showsActions = entry.hasSecondaryActions && !more
                    let pillPartH: CGFloat = entry.allowReaction ? (pillSize.height + gap) : 0
                    let actionsPartH: CGFloat = showsActions ? (gap + actionsSize.height) : 0
                    let totalStackH = pillPartH + previewSize.height + actionsPartH
                    let idealStackTop = localTop - pillPartH
                    let stackTop = max(margin, min(idealStackTop, height - totalStackH - margin))

                    let pillX =
                        entry.outgoing
                        ? max(margin, min(localRight - pillSize.width, width - pillSize.width - margin))
                        : max(margin, min(localLeft, width - pillSize.width - margin))
                    let previewMaxW = min(max(bubble.width, 140), width - margin * 2 - 36)
                    let previewX =
                        entry.outgoing
                        ? max(margin, min(localRight - previewSize.width, width - previewSize.width - margin))
                        : max(margin, min(localLeft, width - previewSize.width - margin))
                    let actionsX =
                        entry.outgoing
                        ? max(margin, min(localRight - actionsSize.width, width - actionsSize.width - margin))
                        : max(margin, min(localLeft, width - actionsSize.width - margin))

                    let pillY = stackTop
                    let previewY = stackTop + pillPartH
                    let actionsY = previewY + previewSize.height + gap

                    ZStack {
                        Rectangle().fill(.ultraThinMaterial)
                        Color.black.opacity(colorScheme == .dark ? 0.42 : 0.22)
                    }
                    .ignoresSafeArea()
                    .allowsHitTesting(false)
                    .transition(.opacity)

                    Color.clear
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .contentShape(Rectangle())
                        .onTapGesture { dismiss() }
                        .background {
                            OverlayOutsideTapDismiss(reading: reading) { dismiss() }
                        }

                    if !previewText.isEmpty {
                        Text(previewText)
                            .font(.body)
                            .multilineTextAlignment(.leading)
                            .lineLimit(5)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .frame(maxWidth: previewMaxW, alignment: .leading)
                            .modifier(MessageBubbleSurface(outgoing: entry.outgoing))
                            .shadow(
                                color: .black.opacity(colorScheme == .dark ? 0.44 : 0.20),
                                radius: 14,
                                y: 5
                            )
                            .onGeometryChange(for: CGSize.self) {
                                $0.size
                            } action: { newSize in
                                if abs(previewSize.width - newSize.width) > 0.5
                                    || abs(previewSize.height - newSize.height) > 0.5
                                {
                                    previewSize = newSize
                                }
                            }
                            .padding(.leading, previewX)
                            .padding(.top, previewY)
                            .allowsHitTesting(false)
                            .accessibilityIdentifier("message-overlay-lifted-bubble")
                            .transition(.opacity)
                    }

                    if entry.allowReaction {
                        VStack(alignment: entry.outgoing ? .trailing : .leading, spacing: 8) {
                            HStack(spacing: 2) {
                                ForEach(Array(choices.enumerated()), id: \.element) { index, emoji in
                                    Button {
                                        apply(emoji, entry: entry)
                                    } label: {
                                        AnimatedReactionGlyph(
                                            emoji: emoji,
                                            size: 30,
                                            trigger: choiceTriggers[index]
                                        )
                                        .frame(width: 44, height: 44)
                                        .background(
                                            isSelectedReaction(emoji, mine: entry.mine)
                                                ? Color.primary.opacity(0.14) : .clear,
                                            in: Circle()
                                        )
                                        .contentShape(Circle())
                                    }
                                    .buttonStyle(VipiPressStyle())
                                    .scaleEffect(emojiScale(index: index, emoji: emoji))
                                    .opacity(reduceMotion || emojiRevealed[index] ? 1 : 0)
                                    .disabled(busy)
                                    .accessibilityLabel(emoji)
                                    .accessibilityAddTraits(
                                        isSelectedReaction(emoji, mine: entry.mine) ? .isSelected : []
                                    )
                                }
                                Button {
                                    withVipiAnimation(
                                        VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                                    ) {
                                        more.toggle()
                                    }
                                } label: {
                                    Image(systemName: "plus")
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.secondary)
                                        .rotationEffect(.degrees(more && !reduceMotion ? 45 : 0))
                                        .frame(width: 34, height: 34)
                                        .background(Color.primary.opacity(0.08), in: Circle())
                                        .frame(width: 44, height: 44)
                                        .contentShape(Circle())
                                }
                                .buttonStyle(VipiPressStyle())
                                .accessibilityLabel("More reactions")
                            }
                            .padding(.horizontal, 6)
                            .padding(.vertical, 4)
                            .background(.regularMaterial, in: Capsule())
                            .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                            .shadow(color: .black.opacity(0.14), radius: 12, y: 4)

                            if more {
                                moreEmojiRow(entry: entry)
                            }
                        }
                        .onGeometryChange(for: CGSize.self) {
                            $0.size
                        } action: { newSize in
                            if abs(pillSize.width - newSize.width) > 0.5 || abs(pillSize.height - newSize.height) > 0.5
                            {
                                pillSize = newSize
                            }
                        }
                        .onGeometryChange(for: CGRect.self) {
                            $0.frame(in: .global)
                        } action: { frame in
                            reading.setOverlayInteractiveFrame("pill", frame: frame)
                        }
                        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: more)
                        .padding(.leading, pillX)
                        .padding(.top, pillY)
                        .id(id)
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .scale(scale: 0.88, anchor: entry.outgoing ? .bottomTrailing : .bottomLeading)
                                    .combined(with: .opacity)
                        )
                    }

                    if entry.hasSecondaryActions && !more {
                        secondaryActionsCard(entry: entry, id: id, actionsX: actionsX, actionsY: actionsY)
                    }
                }
            }
            .animation(
                reduceMotion
                    ? VipiMotion.reducedFade
                    : (activeEntry != nil ? VipiMotion.snappy : VipiMotion.exitFast),
                value: activeEntry != nil
            )
        }
        .allowsHitTesting(activeEntry != nil)
        .sensoryFeedback(VipiHaptics.reactionPick, trigger: reactionPickCount)
        .onChange(of: more) { _, expanded in
            if expanded {
                reading.setOverlayInteractiveFrame("actions", frame: .zero)
            }
        }
        .onChange(of: selected) { _, newValue in
            if let newValue, let entry = registry.items[newValue], entry.canOpenOverlay {
                present(entry)
            } else {
                if newValue != nil {
                    selected = nil
                }
                cleanupPresentation()
            }
        }
        .onDisappear {
            cleanupPresentation()
        }
        .alert(
            "Couldn’t add this reaction",
            isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })
        ) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(error ?? "")
        }
        .fullScreenCover(item: Bindable(registry).grammarSheet) { target in
            GrammarSheetView(
                text: target.text,
                language: target.language,
                messageID: target.id.uuidString,
                speech: target.speech,
                allowCellularDownloads: target.allowCellularDownloads,
                onDismiss: { registry.grammarSheet = nil }
            )
        }
    }

    @ViewBuilder
    private func secondaryActionsCard(
        entry: MessageOverlayRegistry.Entry,
        id: UUID,
        actionsX: CGFloat,
        actionsY: CGFloat
    ) -> some View {
        MessageOverlayQuickActions(
            isSaved: entry.isSaved,
            onToggleSave: entry.onToggleSave.map { toggle in
                {
                    toggle()
                    dismiss()
                }
            },
            onRemind: entry.onRemind.map { remind in
                { preset in
                    remind(preset)
                    dismiss()
                }
            },
            onPinDecision: entry.onPinDecision.map { pin in
                {
                    pin()
                    dismiss()
                }
            },
            onGrammar: entry.onGrammar.map { grammar in
                {
                    grammar()
                    dismiss()
                }
            }
        )
        .onGeometryChange(for: CGSize.self) {
            $0.size
        } action: { newSize in
            if abs(actionsSize.width - newSize.width) > 0.5
                || abs(actionsSize.height - newSize.height) > 0.5
            {
                actionsSize = newSize
            }
        }
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: { frame in
            reading.setOverlayInteractiveFrame("actions", frame: frame)
        }
        .padding(.leading, actionsX)
        .padding(.top, actionsY)
        .id("actions-\(id.uuidString)")
        .transition(
            reduceMotion
                ? .opacity
                : .scale(scale: 0.90, anchor: entry.outgoing ? .topTrailing : .topLeading)
                    .combined(with: .opacity)
        )
    }

    @ViewBuilder
    private func moreEmojiRow(entry: MessageOverlayRegistry.Entry) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 4) {
                ForEach(Array(extendedChoices.enumerated()), id: \.element) { index, emoji in
                    Button {
                        apply(emoji, entry: entry)
                    } label: {
                        AnimatedReactionGlyph(
                            emoji: emoji,
                            size: 28,
                            trigger: extendedTriggers[index]
                        )
                        .frame(width: 44, height: 44)
                        .background(
                            isSelectedReaction(emoji, mine: entry.mine)
                                ? Color.primary.opacity(0.14) : Color.primary.opacity(0.05),
                            in: Circle()
                        )
                        .contentShape(Circle())
                    }
                    .buttonStyle(VipiPressStyle())
                    .scaleEffect(pulsedEmoji == emoji && !reduceMotion ? 1.22 : 1.0)
                    .disabled(busy)
                    .accessibilityLabel(emoji)
                    .accessibilityAddTraits(isSelectedReaction(emoji, mine: entry.mine) ? .isSelected : [])
                }
            }
            HStack(spacing: 8) {
                ReactionEmojiField(text: $input)
                    .frame(width: 150, height: 44)
                Button("Use emoji") { apply(input, entry: entry) }
                    .buttonStyle(.borderedProminent)
                    .disabled(!valid(input, target: entry.target) || busy)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(10)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14))
        .overlay(
            RoundedRectangle(cornerRadius: 14).strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .shadow(color: .black.opacity(0.12), radius: 10, y: 4)
        .transition(
            reduceMotion
                ? .opacity
                : .opacity
                    .combined(
                        with: .scale(
                            scale: 0.94,
                            anchor: entry.outgoing ? .topTrailing : .topLeading)
                    )
                    .combined(with: .move(edge: .top))
        )
    }

    private func isSelectedReaction(_ emoji: String, mine: String?) -> Bool {
        guard let mine else { return false }
        return ReactionGlyphKind.resolve(emoji) == ReactionGlyphKind.resolve(mine)
    }

    private func bumpTrigger(for value: String) {
        let targetKind = ReactionGlyphKind.resolve(value)
        if let index = choices.firstIndex(where: { ReactionGlyphKind.resolve($0) == targetKind }) {
            choiceTriggers[index] += 1
        }
        if let index = extendedChoices.firstIndex(where: { ReactionGlyphKind.resolve($0) == targetKind }) {
            extendedTriggers[index] += 1
        }
    }

    private func emojiScale(index: Int, emoji: String) -> CGFloat {
        guard !reduceMotion else { return 1.0 }
        if pulsedEmoji == emoji { return 1.22 }
        return emojiRevealed[index] ? 1.0 : 0.55
    }

    private func present(_ entry: MessageOverlayRegistry.Entry) {
        staggerTask?.cancel()
        staggerTask = nil
        reading.setCornerArmingMessage(nil)
        onOverlayOpened?()
        more = false
        input = ""
        pulsedEmoji = nil
        emojiRevealed = Array(repeating: reduceMotion, count: choices.count)
        reading.onOverlayDismiss = { dismiss() }
        guard !reduceMotion else { return }
        staggerTask = Task { @MainActor in
            await Task.yield()
            for index in choices.indices {
                if index > 0 {
                    do { try await Task.sleep(for: .milliseconds(28)) } catch { return }
                }
                guard !Task.isCancelled, selected == entry.target.id else { return }
                withAnimation(VipiMotion.bouncyMicro) {
                    emojiRevealed[index] = true
                    choiceTriggers[index] += 1
                }
            }
        }
    }

    private func cleanupPresentation() {
        staggerTask?.cancel()
        staggerTask = nil
        reading.onOverlayDismiss = nil
        reading.clearOverlayInteractiveFrames()
        more = false
        input = ""
        pulsedEmoji = nil
        emojiRevealed = Array(repeating: false, count: choices.count)
    }

    private func dismiss() {
        reading.markOverlayDismissed()
        cleanupPresentation()
        if selected != nil {
            withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                selected = nil
            }
        }
    }

    private func valid(_ value: String, target: MessageActionTarget) -> Bool {
        ChatFeatures.Reaction(message_id: target.id, target_sender_id: target.sender, sequence: 1, emoji: value).valid
    }

    private func apply(_ value: String, entry: MessageOverlayRegistry.Entry) {
        guard !busy, valid(value, target: entry.target) else { return }
        busy = true
        reactionPickCount += 1
        if !reduceMotion {
            withAnimation(VipiMotion.bouncyMicro) {
                pulsedEmoji = value
                bumpTrigger(for: value)
            }
        }
        Task { @MainActor in
            defer { busy = false }
            do {
                let reactTask = Task { @MainActor in
                    try await entry.react(isSelectedReaction(value, mine: entry.mine) ? nil : value)
                }
                if !reduceMotion {
                    try? await Task.sleep(for: .milliseconds(140))
                }
                try await reactTask.value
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
    @MainActor final class Coordinator: NSObject {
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
    func sizeThatFits(_ proposal: ProposedViewSize, uiView: Field, context: Context) -> CGSize? {
        let width = proposal.width ?? 150
        let intrinsic = ceil(uiView.sizeThatFits(CGSize(width: width, height: .greatestFiniteMagnitude)).height)
        return CGSize(width: width, height: max(44, intrinsic))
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
