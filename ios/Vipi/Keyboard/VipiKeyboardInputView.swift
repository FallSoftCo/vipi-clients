import SwiftUI
import UIKit
import VipiCore

/// Pre-allocated single tactile UIKit keycap subview avoiding per-keypress SwiftUI diffing.
@MainActor
private final class VipiKeycapView: UIView {
    private let lipLayer = CALayer()
    private let capLayer = CALayer()
    private let primaryLabel = UILabel()
    private let hintLabel = UILabel()

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        isAccessibilityElement = true
        accessibilityTraits = .keyboardKey

        lipLayer.cornerRadius = 8
        capLayer.cornerRadius = 8
        layer.addSublayer(lipLayer)
        layer.addSublayer(capLayer)

        primaryLabel.textAlignment = .center
        primaryLabel.adjustsFontSizeToFitWidth = true
        primaryLabel.minimumScaleFactor = 0.7
        addSubview(primaryLabel)

        hintLabel.textAlignment = .right
        hintLabel.font = UIFont.systemFont(ofSize: 9.5, weight: .regular)
        addSubview(hintLabel)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let b = bounds
        lipLayer.frame = CGRect(x: 0, y: 1.3, width: b.width, height: b.height)
        capLayer.frame = b
        let hasHint = !(hintLabel.text ?? "").isEmpty && !hintLabel.isHidden
        hintLabel.frame = CGRect(x: 4, y: 2, width: max(0, b.width - 8.5), height: 11)
        primaryLabel.frame = CGRect(
            x: 2,
            y: hasHint ? 4 : 0,
            width: max(0, b.width - 4),
            height: max(0, b.height - (hasHint ? 4 : 0))
        )
    }

    func configure(
        key: Wave1KeySpec,
        shiftState: Wave1ShiftState,
        showHints: Bool,
        isPressed: Bool,
        traits: UITraitCollection
    ) {
        lipLayer.backgroundColor =
            VipiPalette.uiColor(.incomingEdge).resolvedColor(with: traits).cgColor
        capLayer.backgroundColor =
            Self.resolveCapFill(key: key, shift: shiftState, pressed: isPressed, traits: traits)
            .cgColor

        let displayLabel =
            (key.role == .shift && shiftState == .capsLock)
            ? "⇪"
            : key.activeLabel(shiftState: shiftState)
        primaryLabel.text = displayLabel
        primaryLabel.textColor = Self.resolveInk(key: key, shift: shiftState, traits: traits)
        switch key.role {
        case .char:
            primaryLabel.font = UIFont.systemFont(ofSize: 19, weight: .regular)
        case .space, .return:
            primaryLabel.font = UIFont.systemFont(ofSize: 13.5, weight: .medium)
        default:
            primaryLabel.font = UIFont.systemFont(ofSize: 14, weight: .medium)
        }

        if showHints, let hint = key.phoneticHint, !hint.isEmpty, key.role == .char {
            hintLabel.text = hint
            hintLabel.textColor =
                VipiPalette.uiColor(.secondary).resolvedColor(with: traits)
            hintLabel.isHidden = false
        } else {
            hintLabel.text = nil
            hintLabel.isHidden = true
        }

        accessibilityIdentifier = "vipi-key-\(key.id)"
        accessibilityLabel = Self.describeKey(
            key: key,
            shiftState: shiftState,
            showHints: showHints
        )
        setNeedsLayout()
    }

    private static func resolveCapFill(
        key: Wave1KeySpec,
        shift: Wave1ShiftState,
        pressed: Bool,
        traits: UITraitCollection
    ) -> UIColor {
        if key.role == .return {
            return VipiPalette.uiColor(pressed ? .focus : .action).resolvedColor(with: traits)
        }
        if key.role == .shift && shift.isUppercaseActive {
            return VipiPalette.uiColor(.practiceFill).resolvedColor(with: traits)
        }
        if pressed {
            return VipiPalette.uiColor(.subdued).resolvedColor(with: traits)
        }
        switch key.role {
        case .char, .space, .punctuation:
            return VipiPalette.uiColor(.surface).resolvedColor(with: traits)
        default:
            return VipiPalette.uiColor(.subdued).resolvedColor(with: traits)
        }
    }

    private static func resolveInk(
        key: Wave1KeySpec,
        shift: Wave1ShiftState,
        traits: UITraitCollection
    ) -> UIColor {
        if key.role == .return {
            return VipiPalette.uiColor(.onAction).resolvedColor(with: traits)
        }
        if key.role == .shift && shift.isUppercaseActive {
            return VipiPalette.uiColor(.practiceInk).resolvedColor(with: traits)
        }
        return VipiPalette.uiColor(.ink).resolvedColor(with: traits)
    }

    static func describeKey(
        key: Wave1KeySpec,
        shiftState: Wave1ShiftState,
        showHints: Bool
    ) -> String {
        switch key.role {
        case .char:
            let glyph = key.activeLabel(shiftState: shiftState)
            if showHints, let hint = key.phoneticHint, !hint.isEmpty {
                return String(
                    format: String(localized: "%1$@, phonetic %2$@"),
                    glyph,
                    hint
                )
            }
            if !key.longPressVariants.isEmpty {
                let accentDesc = String(
                    format: String(localized: "Accent options for %1$@"),
                    glyph
                )
                return "\(glyph), \(accentDesc)"
            }
            return glyph
        case .shift:
            switch shiftState {
            case .lower: return String(localized: "Keyboard shift")
            case .shiftedOnce: return String(localized: "Keyboard shift active")
            case .capsLock: return String(localized: "Keyboard caps lock")
            }
        case .backspace:
            return String(localized: "Keyboard delete")
        case .layerNumbers:
            return String(localized: "Keyboard numbers")
        case .layerSymbols:
            return String(localized: "Keyboard symbols")
        case .layerLetters:
            return String(localized: "Keyboard letters")
        case .layerEmoji:
            return String(localized: "Keyboard emoji")
        case .languageToggle:
            return String(
                format: String(localized: "Switch keyboard language, %1$@"),
                key.primary
            )
        case .space, .punctuation, .dictate, .return:
            return key.primary
        }
    }
}

/// Horizontal slide-to-select diacritic variant popover anchored above a held keycap.
@MainActor
private final class VipiDiacriticFanView: UIView {
    private var cellLabels: [UILabel] = []

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        layer.cornerRadius = 10
        layer.borderWidth = 1
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func update(popup: VipiDiacriticPopupState, containerWidth: CGFloat, traits: UITraitCollection) {
        backgroundColor = VipiPalette.uiColor(.surface).resolvedColor(with: traits)
        layer.borderColor = VipiPalette.uiColor(.outline).resolvedColor(with: traits).cgColor

        let cellW: CGFloat = 40
        let cellH: CGFloat = 42
        let stripW = CGFloat(popup.variants.count) * cellW
        let rawLeft = CGFloat(popup.anchorRect.centerX) - stripW * 0.5
        let clampedLeft = min(max(4, rawLeft), max(4, containerWidth - stripW - 4))
        let top = max(2, CGFloat(popup.anchorRect.top) - cellH - 6)
        frame = CGRect(x: clampedLeft, y: top, width: stripW, height: cellH)

        while cellLabels.count < popup.variants.count {
            let lbl = UILabel()
            lbl.textAlignment = .center
            lbl.font = UIFont.systemFont(ofSize: 18, weight: .medium)
            lbl.layer.cornerRadius = 7
            lbl.layer.masksToBounds = true
            addSubview(lbl)
            cellLabels.append(lbl)
        }
        for (idx, lbl) in cellLabels.enumerated() {
            if idx < popup.variants.count {
                lbl.isHidden = false
                lbl.text = popup.variants[idx]
                lbl.frame = CGRect(
                    x: CGFloat(idx) * cellW + 3,
                    y: 3,
                    width: cellW - 6,
                    height: cellH - 6
                )
                let selected = idx == popup.selectedIndex
                lbl.backgroundColor =
                    selected
                    ? VipiPalette.uiColor(.action).resolvedColor(with: traits)
                    : .clear
                lbl.textColor =
                    VipiPalette.uiColor(selected ? .onAction : .ink).resolvedColor(with: traits)
            } else {
                lbl.isHidden = true
            }
        }
    }
}

/// Native low-latency UIKit `UIInputView` for Vipi's Wave 1 Built-In Multilingual Keyboard.
/// Pairs the single unified `LiveComposerLensView` top strip (`38 pt`) with pre-allocated tactile
/// `VipiKeycapView` subviews (`216 pt` 4-row deck) and zero stacked accessory bars.
@MainActor
final class VipiKeyboardInputView: UIInputView {
    static let deckHeight: CGFloat = 216
    static let fullHeight: CGFloat = LiveComposerLensView.stripHeight + deckHeight

    let controller: VipiKeyboardController
    weak var attachedTextView: UITextView?
    var onReturn: () -> Void

    private let stripHost: UIHostingController<LiveComposerLensView>
    private let deckContainer = UIView()
    private let diacriticFan = VipiDiacriticFanView()
    private var keycapPool: [VipiKeycapView] = []
    private(set) var activeHitRects: [Wave1KeyHitRect] = []

    private var touchIds: [ObjectIdentifier: Int] = [:]
    private var nextTouchId: Int = 1
    private var longPressTask: Task<Void, Never>?
    private var backspaceRepeatTask: Task<Void, Never>?

    init(
        controller: VipiKeyboardController,
        attachedTextView: UITextView? = nil,
        onReturn: @escaping () -> Void = {}
    ) {
        self.controller = controller
        self.attachedTextView = attachedTextView
        self.onReturn = onReturn
        self.stripHost = UIHostingController(
            rootView: Self.makeStripView(
                controller: controller,
                textViewProvider: { nil },
                refreshDeck: {}
            )
        )
        super.init(
            frame: CGRect(x: 0, y: 0, width: 390, height: Self.fullHeight),
            inputViewStyle: .keyboard
        )
        allowsSelfSizing = true
        isMultipleTouchEnabled = true
        accessibilityIdentifier = "vipi-builtin-keyboard-input-view"
        accessibilityLabel = String(localized: "Vipi multilingual keyboard")

        stripHost.view.backgroundColor = .clear
        addSubview(stripHost.view)

        deckContainer.isMultipleTouchEnabled = true
        deckContainer.accessibilityIdentifier = "vipi-keyboard-key-deck"
        addSubview(deckContainer)

        diacriticFan.isHidden = true
        deckContainer.addSubview(diacriticFan)

        refreshAll()
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override var intrinsicContentSize: CGSize {
        switch controller.fallbackDecision.route {
        case .osSystemKeyboard:
            return .zero
        case .hardwarePassthrough:
            return CGSize(width: UIView.noIntrinsicMetric, height: LiveComposerLensView.stripHeight)
        case .vipiBuiltinKeyboard:
            return CGSize(width: UIView.noIntrinsicMetric, height: Self.fullHeight)
        }
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let w = bounds.width
        let stripH = LiveComposerLensView.stripHeight
        stripHost.view.frame = CGRect(x: 0, y: 0, width: w, height: stripH)
        let showDeck = controller.fallbackDecision.route == .vipiBuiltinKeyboard
        deckContainer.isHidden = !showDeck
        deckContainer.frame = CGRect(
            x: 0,
            y: stripH,
            width: w,
            height: showDeck ? Self.deckHeight : 0
        )
        rebuildKeycaps()
    }

    func refreshAll() {
        backgroundColor = VipiPalette.uiColor(.incoming).resolvedColor(with: traitCollection)
        deckContainer.backgroundColor = backgroundColor
        stripHost.rootView = Self.makeStripView(
            controller: controller,
            textViewProvider: { [weak self] in self?.attachedTextView },
            refreshDeck: { [weak self] in self?.refreshAll() }
        )
        invalidateIntrinsicContentSize()
        rebuildKeycaps()
    }

    private static func makeStripView(
        controller: VipiKeyboardController,
        textViewProvider: @escaping () -> UITextView?,
        refreshDeck: @escaping () -> Void
    ) -> LiveComposerLensView {
        LiveComposerLensView(
            stripState: controller.unifiedStripState,
            onToggleLanguage: {
                controller.toggleLanguageMode()
                if let tv = textViewProvider() { controller.applyToTextView(tv) }
                VipiHaptics.scriptSwitchDoubleTap()
                refreshDeck()
            },
            onTogglePhoneticHints: {
                controller.togglePhoneticHints()
                VipiHaptics.selectionChanged()
                refreshDeck()
            },
            onSelectCandidate: { candidate in
                controller.onCandidateTapped(candidate)
                if let tv = textViewProvider() { controller.applyToTextView(tv) }
                VipiHaptics.selectionChanged()
                refreshDeck()
            },
            onTapLensPreview: {
                controller.onLensPreviewTapped()
                refreshDeck()
            }
        )
    }

    private func rebuildKeycaps() {
        let deckW = deckContainer.bounds.width
        let deckH = deckContainer.bounds.height
        guard deckW > 0, deckH > 0, controller.isBuiltInDeckVisible else {
            activeHitRects = []
            for view in keycapPool { view.isHidden = true }
            diacriticFan.isHidden = true
            return
        }

        let rows = controller.activeRows
        let vPad: Double = 6
        let rowGap: Double = 7
        let hPad: Double = 5
        let keyGap: Double = 5
        let rowCount = max(1, rows.count)
        let usableH = max(1.0, Double(deckH) - vPad * 2.0 - rowGap * Double(rowCount - 1))
        let rowH = usableH / Double(rowCount)

        let rects = Wave1KeyboardEngine.layoutDeckRects(
            rows: rows,
            deckWidthPx: Double(deckW),
            deckTopPx: vPad,
            rowHeightPx: rowH,
            rowGapPx: rowGap,
            horizontalPadPx: hPad,
            keyGapPx: keyGap
        )
        activeHitRects = rects

        while keycapPool.count < rects.count {
            let cap = VipiKeycapView(frame: .zero)
            deckContainer.insertSubview(cap, belowSubview: diacriticFan)
            keycapPool.append(cap)
        }

        let shift = controller.shiftState
        let showHints = controller.phoneticHintsEnabled
        let pressedId = controller.activePressedKeyId
        for (idx, cap) in keycapPool.enumerated() {
            if idx < rects.count {
                let r = rects[idx]
                cap.isHidden = false
                cap.frame = CGRect(x: r.left, y: r.top, width: r.width, height: r.height)
                cap.configure(
                    key: r.key,
                    shiftState: shift,
                    showHints: showHints,
                    isPressed: r.key.id == pressedId,
                    traits: traitCollection
                )
            } else {
                cap.isHidden = true
            }
        }

        if let popup = controller.activeDiacriticPopup {
            diacriticFan.isHidden = false
            diacriticFan.update(popup: popup, containerWidth: deckW, traits: traitCollection)
        } else {
            diacriticFan.isHidden = true
        }
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard !controller.shouldYieldToSystemKeyboard else { return }
        let nowMs = Self.nowMilliseconds()
        for touch in touches {
            let pt = touch.location(in: deckContainer)
            guard pt.y >= 0,
                let hit = Wave1KeyboardEngine.resolveHitKey(
                    touchX: Double(pt.x),
                    touchY: Double(pt.y),
                    rects: activeHitRects,
                    shiftState: controller.shiftState,
                    bigramExpandPx: 2.5
                )
            else { continue }

            let tid = nextTouchId
            nextTouchId += 1
            touchIds[ObjectIdentifier(touch)] = tid
            cancelActiveTimers()

            controller.onKeyDown(key: hit.key, rect: hit, touchId: tid, nowMs: nowMs)
            if let tv = attachedTextView { controller.applyToTextView(tv) }
            VipiHaptics.selectionChanged()

            if hit.key.role == .backspace {
                startBackspaceRepeatTimer()
            } else if !hit.key.longPressVariants.isEmpty {
                startLongPressTimer(touchId: tid)
            }
        }
        refreshAll()
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard !controller.shouldYieldToSystemKeyboard else { return }
        for touch in touches {
            guard let tid = touchIds[ObjectIdentifier(touch)] else { continue }
            let pt = touch.location(in: deckContainer)
            controller.onPointerMove(
                touchId: tid,
                touchX: Double(pt.x),
                touchY: Double(pt.y)
            )
        }
        if let tv = attachedTextView { controller.applyToTextView(tv) }
        refreshAll()
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        cancelActiveTimers()
        let nowMs = Self.nowMilliseconds()
        for touch in touches {
            guard let tid = touchIds.removeValue(forKey: ObjectIdentifier(touch)) else { continue }
            controller.onKeyUp(touchId: tid, nowMs: nowMs, onReturnAction: onReturn)
        }
        if let tv = attachedTextView { controller.applyToTextView(tv) }
        refreshAll()
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        cancelActiveTimers()
        for touch in touches {
            touchIds.removeValue(forKey: ObjectIdentifier(touch))
        }
        refreshAll()
    }

    private func startLongPressTimer(touchId: Int) {
        longPressTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .milliseconds(Wave1KeyboardEngine.longPressDiacriticMs))
            guard let self, !Task.isCancelled else { return }
            if self.controller.onLongPressThresholdReached(touchId: touchId) {
                VipiHaptics.reactionMenuOpen()
                self.refreshAll()
            }
        }
    }

    private func startBackspaceRepeatTimer() {
        let startMs = Self.nowMilliseconds()
        backspaceRepeatTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .milliseconds(Wave1KeyboardEngine.holdBackspaceInitialMs))
            while let self, !Task.isCancelled {
                let elapsed = Self.nowMilliseconds() - startMs
                self.controller.onHoldBackspaceTick(elapsedHoldMs: elapsed)
                if let tv = self.attachedTextView { self.controller.applyToTextView(tv) }
                VipiHaptics.selectionChanged()
                self.refreshAll()
                try? await Task.sleep(for: .milliseconds(Wave1KeyboardEngine.holdBackspaceRepeatMs))
            }
        }
    }

    private func cancelActiveTimers() {
        longPressTask?.cancel()
        longPressTask = nil
        backspaceRepeatTask?.cancel()
        backspaceRepeatTask = nil
    }

    private static func nowMilliseconds() -> Int64 {
        Int64(ProcessInfo.processInfo.systemUptime * 1000.0)
    }
}

/// Attaches `VipiKeyboardInputView` to a `UITextView` inside `Chats` and `"Me"`, and automatically
/// yields (`inputView = nil`) to the native iOS keyboard on password, OTP, auth, email, URL, and
/// `@username` fields.
@MainActor
enum VipiKeyboardAttachment {
    @discardableResult
    static func syncInputView(
        for textView: UITextView,
        controller: VipiKeyboardController,
        semanticOverride: KeyboardFieldSemanticType? = nil,
        hasHardwareKeyboard: Bool = false,
        onReturn: @escaping () -> Void = {}
    ) -> KeyboardFallbackDecision {
        let decision = controller.inspectTextInputTraits(
            isSecureTextEntry: textView.isSecureTextEntry,
            textContentType: textView.textContentType,
            keyboardType: textView.keyboardType,
            semanticOverride: semanticOverride,
            hasHardwareKeyboard: hasHardwareKeyboard
        )
        // Always enforce zero separate inputAccessoryView so toolbars never stack!
        textView.inputAccessoryView = nil

        if decision.route == .osSystemKeyboard {
            if textView.inputView != nil {
                textView.inputView = nil
                textView.reloadInputViews()
            }
            return decision
        }

        if let existing = textView.inputView as? VipiKeyboardInputView,
            existing.controller === controller
        {
            existing.attachedTextView = textView
            existing.onReturn = onReturn
            existing.refreshAll()
        } else {
            textView.inputView = VipiKeyboardInputView(
                controller: controller,
                attachedTextView: textView,
                onReturn: onReturn
            )
            textView.reloadInputViews()
        }
        return decision
    }
}
