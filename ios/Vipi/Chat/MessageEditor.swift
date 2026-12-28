import SwiftUI
import UIKit

/// Height caps for DM and group composers so multi-line drafts and stacked notices
/// scroll internally instead of pushing the Send button or timeline off 375x667 screens.
enum ComposerLayoutPolicy {
    static let compactScreenHeightThreshold: CGFloat = 700

    static func isCompactHeight(_ height: CGFloat) -> Bool {
        height.isFinite && height > 0 && height < compactScreenHeightThreshold
    }

    static func maxEditorLines(
        verticalSizeClass: UserInterfaceSizeClass?,
        isAccessibilitySize: Bool,
        containerHeight: CGFloat
    ) -> Int {
        if verticalSizeClass == .compact { return 2 }
        if isAccessibilitySize { return 3 }
        if isCompactHeight(containerHeight) { return 4 }
        return 6
    }

    static func maxNoticeStackHeight(containerHeight: CGFloat) -> CGFloat {
        isCompactHeight(containerHeight) ? 140 : 220
    }

    @MainActor static func currentWindowHeight() -> CGFloat {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let activeScene = scenes.first { $0.activationState == .foregroundActive } ?? scenes.first
        if let keyHeight = activeScene?.windows.first(where: \.isKeyWindow)?.bounds.height, keyHeight > 0 {
            return keyHeight
        }
        return activeScene?.screen.bounds.height ?? 844
    }
}

/// Keep the empty-state prompt in the same SwiftUI layer as the composer.
struct MessageEditor: View {
    @Binding var text: String
    let placeholder: String
    let focus: Binding<Bool>
    let maximumBytes: Int
    let rejected: () -> Void
    var onSelectionChange: ((NSRange) -> Void)? = nil
    var onMarkedTextChange: ((Bool) -> Void)? = nil
    var hideVisualText: Bool = false
    var accessibilityHintText: String? = nil
    var accessibilityIdentifier: String? = nil
    var contentInsets: UIEdgeInsets = .zero
    var minimumHeight: CGFloat = 0

    var body: some View {
        NativeMessageEditor(
            text: $text, placeholder: placeholder, focus: focus,
            maximumBytes: maximumBytes, rejected: rejected,
            onSelectionChange: onSelectionChange,
            onMarkedTextChange: onMarkedTextChange,
            hideVisualText: hideVisualText,
            accessibilityHintText: accessibilityHintText,
            accessibilityIdentifier: accessibilityIdentifier,
            contentInsets: contentInsets,
            minimumHeight: minimumHeight
        )
        .overlay(alignment: .topLeading) {
            if text.isEmpty && !hideVisualText {
                Text(verbatim: placeholder)
                    .font(.body).foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1).allowsHitTesting(false).accessibilityHidden(true)
                    .padding(.top, contentInsets.top)
                    .padding(.leading, contentInsets.left)
                    .padding(.trailing, contentInsets.right)
                    .contentTransition(.opacity)
                    .vipiAnimation(VipiMotion.inkCrossfade, reduced: VipiMotion.reducedFade, value: placeholder)
            }
        }
    }
}

/// Keep rejected pastes out of the native editor as well as the saved draft.
/// Rejecting only a SwiftUI Binding write leaves the field's editing buffer
/// showing text that was never accepted by the model.
struct NativeMessageEditor: UIViewRepresentable {
    @Binding var text: String
    let placeholder: String
    let focus: Binding<Bool>
    let maximumBytes: Int
    let rejected: () -> Void
    var onSelectionChange: ((NSRange) -> Void)? = nil
    var onMarkedTextChange: ((Bool) -> Void)? = nil
    var hideVisualText: Bool = false
    var accessibilityHintText: String? = nil
    var accessibilityIdentifier: String? = nil
    var contentInsets: UIEdgeInsets = .zero
    var minimumHeight: CGFloat = 0
    @Environment(\.isEnabled) private var enabled
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    func makeCoordinator() -> Coordinator { Coordinator(self) }
    func makeUIView(context: Context) -> DraftTextView {
        let view = DraftTextView.messageEditor()
        view.delegate = context.coordinator
        view.backgroundColor = .clear
        view.textContainerInset = contentInsets
        view.textContainer.lineFragmentPadding = 0
        view.isScrollEnabled = true
        view.adjustsFontForContentSizeCategory = true
        let baseFont = UIFont.preferredFont(
            forTextStyle: .body,
            compatibleWith: UITraitCollection(
                preferredContentSizeCategory: ArabicTypography.uiContentSizeCategory(for: typeSize)))
        let scaled = ArabicTypography.scaledFont(baseFont, for: text)
        if view.font != scaled { view.font = scaled }
        view.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        view.autocapitalizationType = .sentences
        return view
    }
    func updateUIView(_ view: DraftTextView, context: Context) {
        context.coordinator.isUpdatingUIView = true
        defer { context.coordinator.isUpdatingUIView = false }
        context.coordinator.parent = self
        let baseFont = UIFont.preferredFont(
            forTextStyle: .body,
            compatibleWith: UITraitCollection(
                preferredContentSizeCategory: ArabicTypography.uiContentSizeCategory(for: typeSize)))
        let scaled = ArabicTypography.scaledFont(baseFont, for: text)
        if view.font != scaled { view.font = scaled }
        if view.textContainerInset != contentInsets {
            view.textContainerInset = contentInsets
        }
        view.textColor = hideVisualText ? .clear : VipiPalette.uiColor(.ink)
        view.tintColor = hideVisualText ? .clear : VipiPalette.uiColor(.focus)
        // Disable spell-check/autocorrection decorations while the translated overlay is visible so
        // red UITextChecker squiggles never float above the substituted words at mismatched coordinates.
        var didChangeInputTraits = false
        let desiredSpell: UITextSpellCheckingType = hideVisualText ? .no : .default
        if view.spellCheckingType != desiredSpell {
            view.spellCheckingType = desiredSpell
            didChangeInputTraits = true
        }
        let desiredAuto: UITextAutocorrectionType = hideVisualText ? .no : .default
        if view.autocorrectionType != desiredAuto {
            view.autocorrectionType = desiredAuto
            didChangeInputTraits = true
        }
        if #available(iOS 17.0, *) {
            let desiredInline: UITextInlinePredictionType = hideVisualText ? .no : .default
            if view.inlinePredictionType != desiredInline {
                view.inlinePredictionType = desiredInline
                didChangeInputTraits = true
            }
        }
        if didChangeInputTraits && view.isFirstResponder {
            view.reloadInputViews()
        }
        let targetAlpha: CGFloat = hideVisualText ? 0.02 : 1.0
        if abs(view.alpha - targetAlpha) > 0.001 {
            view.alpha = targetAlpha
        }
        view.accessibilityLabel = placeholder
        view.accessibilityHint = accessibilityHintText
        if let accessibilityIdentifier {
            view.accessibilityIdentifier = accessibilityIdentifier
        }
        view.isEditable = enabled
        var didReplaceText = false
        if view.text != text, view.markedTextRange == nil {
            view.text = text
            didReplaceText = true
        }
        if didReplaceText {
            if !view.isFirstResponder {
                let end = (view.text as NSString).length
                view.selectedRange = NSRange(location: end, length: 0)
            }
            let range = view.selectedRange
            let hasMarked = view.markedTextRange != nil
            Task { @MainActor [weak coordinator = context.coordinator] in
                coordinator?.parent.onMarkedTextChange?(hasMarked)
                coordinator?.parent.onSelectionChange?(range)
            }
        }
        let shouldFocus = focus.wrappedValue && enabled
        if shouldFocus != view.isFirstResponder {
            context.coordinator.syncFocus(shouldFocus, on: view)
        } else {
            context.coordinator.clearPendingFocus()
        }
    }
    func sizeThatFits(_ proposal: ProposedViewSize, uiView: DraftTextView, context: Context) -> CGSize? {
        guard let width = proposal.width, width > 0 else { return nil }
        let vertical = contentInsets.top + contentInsets.bottom
        let line = ceil(uiView.font?.lineHeight ?? 22)
        let floorHeight = max(minimumHeight, line + vertical)
        let measured = uiView.sizeThatFits(CGSize(width: width, height: .greatestFiniteMagnitude))
        // Large text and a software keyboard still need room for the native
        // navigation bar and a visible validation message. The draft scrolls
        // inside the editor rather than pushing controls off the screen.
        let containerHeight = uiView.window?.bounds.height ?? uiView.window?.windowScene?.screen.bounds.height ?? 0
        let resolvedHeight = containerHeight > 0 ? containerHeight : ComposerLayoutPolicy.currentWindowHeight()
        let lines = CGFloat(
            ComposerLayoutPolicy.maxEditorLines(
                verticalSizeClass: verticalSizeClass,
                isAccessibilitySize: typeSize.isAccessibilitySize,
                containerHeight: resolvedHeight
            ))
        // Extra 4pt vertical cushion keeps line 1 ascenders and line N descenders unclipped.
        let desired = min(max(floorHeight, ceil(measured.height) + 4), ceil(line * lines) + vertical + 4)
        // VStack proposes the space left after wrapped validation/recovery
        // copy. Respect it so a longer error cannot push above navigation.
        let available = proposal.height.flatMap { $0.isFinite ? $0 : nil } ?? desired
        return CGSize(width: width, height: max(floorHeight, min(desired, available)))
    }

    @MainActor final class Coordinator: NSObject, UITextViewDelegate {
        var parent: NativeMessageEditor
        var isUpdatingUIView = false
        private var pendingFocus: Bool?
        init(_ parent: NativeMessageEditor) { self.parent = parent }
        func clearPendingFocus() { pendingFocus = nil }
        func syncFocus(_ desired: Bool, on view: DraftTextView) {
            guard pendingFocus != desired else { return }
            pendingFocus = desired
            DispatchQueue.main.async { [weak self, weak view] in
                guard let self, let view, view.window != nil, self.pendingFocus == desired else { return }
                self.pendingFocus = nil
                if desired && view.isEditable && !view.isFirstResponder {
                    _ = view.becomeFirstResponder()
                } else if !desired && view.isFirstResponder {
                    _ = view.resignFirstResponder()
                }
            }
        }
        func textView(_ textView: UITextView, shouldChangeTextIn range: NSRange, replacementText text: String) -> Bool {
            let current = textView.text ?? ""
            guard let range = Range(range, in: current) else { return false }
            let proposed = current.replacingCharacters(in: range, with: text)
            guard proposed.utf8.count <= parent.maximumBytes else {
                parent.rejected()
                return false
            }
            return true
        }
        func textViewDidChange(_ textView: UITextView) {
            if parent.hideVisualText {
                textView.textColor = VipiPalette.uiColor(.ink)
                textView.tintColor = VipiPalette.uiColor(.focus)
                textView.alpha = 1.0
                textView.spellCheckingType = .default
                textView.autocorrectionType = .default
                if #available(iOS 17.0, *) {
                    textView.inlinePredictionType = .default
                }
            }
            let nextText = textView.text ?? ""
            parent.text = nextText
            let baseFont = UIFont.preferredFont(
                forTextStyle: .body,
                compatibleWith: UITraitCollection(
                    preferredContentSizeCategory: ArabicTypography.uiContentSizeCategory(for: parent.typeSize)))
            let targetFont = ArabicTypography.scaledFont(baseFont, for: nextText)
            if textView.font?.pointSize != targetFont.pointSize {
                textView.font = targetFont
            }
            parent.onMarkedTextChange?(textView.markedTextRange != nil)
            parent.onSelectionChange?(textView.selectedRange)
            textView.invalidateIntrinsicContentSize()
        }
        func textViewDidChangeSelection(_ textView: UITextView) {
            guard !isUpdatingUIView else { return }
            parent.onMarkedTextChange?(textView.markedTextRange != nil)
            parent.onSelectionChange?(textView.selectedRange)
        }
        func textViewDidBeginEditing(_ textView: UITextView) {
            if !parent.focus.wrappedValue { parent.focus.wrappedValue = true }
            guard !isUpdatingUIView else { return }
            parent.onMarkedTextChange?(textView.markedTextRange != nil)
            parent.onSelectionChange?(textView.selectedRange)
        }
        func textViewDidEndEditing(_ textView: UITextView) {
            if parent.focus.wrappedValue { parent.focus.wrappedValue = false }
        }
    }
}

@MainActor final class DraftTextView: UITextView {
    static func messageEditor() -> DraftTextView {
        // UIKit's TextKit 2 viewport renders a long single paragraph blank at
        // large text sizes, even with a valid caret and retained native text.
        // The explicit compatibility constructor keeps bounded plain drafts
        // visible and editable. Do not trigger an implicit engine switch by
        // accessing layoutManager after editing has begun.
        DraftTextView(usingTextLayoutManager: false)
    }
}
