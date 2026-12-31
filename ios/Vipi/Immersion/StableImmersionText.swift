import SwiftUI
import CryptoKit
import UIKit
import VipiCore

/// A native inline attachment reserves the same geometry for every word face.
/// Its visible text remains available to accessibility and selection/copy.
final class ImmersionWordAttachment: NSTextAttachment {
    let displayed: String
    let forms: [String]
    let font: UIFont
    let measureFont: UIFont
    let ink: UIColor
    let fill: UIColor
    let spokenFill: UIColor
    let spokenInk: UIColor
    let trailingWidth: CGFloat
    let copySlotID: Int?
    let copyShowsOriginal: Bool
    let copyRun: ImmersionCopyRun
    let writingDirection: NSWritingDirection
    let extraVerticalPadding: CGFloat
    var playingRange: NSRange?
    var voicePracticeHighlight: VoicePracticeInlineHighlight?
    @MainActor init(
        displayed: String, forms: [String], font: UIFont, measureFont: UIFont? = nil, ink: UIColor,
        trailingWidth: CGFloat = 0, copySlotID: Int? = nil, copyShowsOriginal: Bool = true,
        copyRun: ImmersionCopyRun? = nil, fill: UIColor? = nil, spokenFill: UIColor? = nil, spokenInk: UIColor? = nil,
        writingDirection: NSWritingDirection = .natural, extraVerticalPadding: CGFloat = 0
    ) {
        self.displayed = displayed
        self.forms = forms
        self.font = font
        self.measureFont = measureFont ?? font
        self.ink = ink
        self.fill = fill ?? VipiPalette.uiColor(.practiceFill)
        self.spokenFill = spokenFill ?? VipiPalette.uiColor(.spokenFill)
        self.spokenInk = spokenInk ?? VipiPalette.uiColor(.spokenInk)
        self.trailingWidth = trailingWidth
        self.copySlotID = copySlotID
        self.copyShowsOriginal = copyShowsOriginal
        self.copyRun = copyRun ?? .init(text: displayed, slotID: copySlotID, showsOriginal: copyShowsOriginal)
        self.writingDirection = writingDirection
        self.extraVerticalPadding = extraVerticalPadding
        super.init(data: nil, ofType: nil)
        accessibilityLabel = displayed
    }
    required init?(coder: NSCoder) { return nil }
    private var attributes: [NSAttributedString.Key: Any] {
        let paragraph = NSMutableParagraphStyle()
        paragraph.alignment = .center
        paragraph.lineBreakMode = .byWordWrapping
        paragraph.baseWritingDirection = writingDirection
        return [.font: font, .foregroundColor: ink, .paragraphStyle: paragraph]
    }
    private var measureAttributes: [NSAttributedString.Key: Any] {
        let paragraph = NSMutableParagraphStyle()
        paragraph.alignment = .center
        paragraph.lineBreakMode = .byWordWrapping
        paragraph.baseWritingDirection = writingDirection
        return [.font: measureFont, .foregroundColor: ink, .paragraphStyle: paragraph]
    }
    override func attachmentBounds(
        for textContainer: NSTextContainer?, proposedLineFragment lineFrag: CGRect, glyphPosition position: CGPoint,
        characterIndex charIndex: Int
    ) -> CGRect {
        let available = max(
            1, (textContainer?.size.width ?? lineFrag.width) - 2 * (textContainer?.lineFragmentPadding ?? 0))
        let natural = forms.map { ($0 as NSString).size(withAttributes: [.font: measureFont]).width }.max() ?? 0
        // Keep immediate closing punctuation on the attachment's line even
        // when a complete phrase needs several lines inside its stable block.
        let width = min(available - min(available * 0.25, trailingWidth), ceil(natural) + 8)
        let height =
            forms.map {
                ($0 as NSString).boundingRect(
                    with: CGSize(width: max(1, width - 8), height: .greatestFiniteMagnitude),
                    options: [.usesLineFragmentOrigin, .usesFontLeading], attributes: measureAttributes, context: nil
                ).height
            }.max() ?? measureFont.lineHeight
        let pad = extraVerticalPadding
        return CGRect(x: 0, y: measureFont.descender - 2 - pad, width: width, height: ceil(height) + 4 + pad * 2)
    }
    override func image(forBounds bounds: CGRect, textContainer: NSTextContainer?, characterIndex charIndex: Int)
        -> UIImage?
    {
        guard bounds.width > 0, bounds.height > 0 else { return nil }
        return UIGraphicsImageRenderer(size: bounds.size).image { rendererCtx in
            let trimmed: NSRange? = playingRange.flatMap { raw in
                let t = ImmersionHighlightRange.trimmedWordRange(raw, in: displayed as NSString)
                return t.location != NSNotFound && t.length > 0 ? t : nil
            }
            let pillActive = trimmed != nil
            if let practice = voicePracticeHighlight, !pillActive {
                let strokeRect = CGRect(
                    x: 2.0,
                    y: 2.0,
                    width: max(2, bounds.width - 4.0),
                    height: max(4, bounds.height - 4.0)
                )
                HandmadeHighlighterRenderer.drawTwoPassStroke(
                    in: rendererCtx.cgContext,
                    rect: strokeRect,
                    seed: practice.seed,
                    status: practice.status,
                    isDark: practice.isDark,
                    accompaniesPolish: practice.accompaniesPolish,
                    horizontalBleed: practice.status == .polish ? 3.0 : 2.0,
                    verticalBleed: practice.status == .polish ? 1.8 : 1.0,
                    boundsClamp: CGRect(origin: .zero, size: bounds.size)
                )
            } else {
                (pillActive ? spokenFill : fill).setFill()
                UIBezierPath(roundedRect: CGRect(origin: .zero, size: bounds.size), cornerRadius: 6).fill()
            }
            var drawAttributes = attributes
            if pillActive {
                drawAttributes[.foregroundColor] = spokenInk
            } else if voicePracticeHighlight != nil {
                let style: UIUserInterfaceStyle = voicePracticeHighlight?.isDark == true ? .dark : .light
                drawAttributes[.foregroundColor] =
                    VipiPalette.uiColor(.ink).resolvedColor(with: UITraitCollection(userInterfaceStyle: style))
            }
            let text = NSAttributedString(string: ImmersionBidi.isolate(displayed), attributes: drawAttributes)
            let verticalInset = 2 + extraVerticalPadding
            let innerHeight = max(1, bounds.height - verticalInset * 2)
            let textSize = text.boundingRect(
                with: CGSize(width: max(1, bounds.width - 8), height: .greatestFiniteMagnitude),
                options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil
            ).height
            let drawY = verticalInset + max(0, (innerHeight - textSize) / 2)
            text.draw(
                with: CGRect(x: 4, y: drawY, width: max(1, bounds.width - 8), height: innerHeight),
                options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
        }
    }
}

@MainActor private final class ImmersionPlainWordTap: UITapGestureRecognizer {
    override func canPrevent(_ preventedGestureRecognizer: UIGestureRecognizer) -> Bool { false }
    override func canBePrevented(by preventingGestureRecognizer: UIGestureRecognizer) -> Bool { false }
}

@MainActor final class ImmersionAccessibilityElement: UIAccessibilityElement {
    var activate: (() -> Void)?
    var frame: (() -> CGRect)?
    override func accessibilityActivate() -> Bool {
        guard let activate else { return false }
        activate()
        return true
    }
    override var accessibilityFrame: CGRect {
        get { frame?() ?? .zero }
        set {}
    }
}

@MainActor final class ImmersionNativeTextView: UITextView {
    var variants: [NSAttributedString] = []
    var reserveKey = ""
    var reserveHeight: CGFloat = 0
    var contentIdentity = ""
    var measurementContext = ""
    var renderingIdentity = ""
    let measurer: UITextView = {
        let view = UITextView(usingTextLayoutManager: false)
        view.textContainerInset = .zero
        view.textContainer.lineFragmentPadding = 0
        view.isScrollEnabled = false
        return view
    }()
    func visibleText(in range: NSRange? = nil) -> String {
        let selected = attributedText.attributedSubstring(
            from: range ?? NSRange(location: 0, length: attributedText.length))
        var runs: [ImmersionCopyRun] = []
        selected.enumerateAttributes(in: NSRange(location: 0, length: selected.length)) { attributes, part, _ in
            if let word = attributes[.attachment] as? ImmersionWordAttachment {
                runs.append(word.copyRun)
            } else {
                let raw = (selected.string as NSString).substring(with: part)
                let cleaned = ImmersionBidi.stripIsolates(raw)
                if !cleaned.isEmpty {
                    runs.append(.init(text: cleaned))
                }
            }
        }
        return ImmersionCopyText.compose(runs)
    }
    var onPlayMessage: (() -> Void)?
    func wordID(atLocalPoint point: CGPoint) -> Int? {
        guard attributedText.length > 0 else { return nil }
        let local = CGPoint(x: point.x - textContainerInset.left, y: point.y - textContainerInset.top)
        layoutManager.ensureLayout(for: textContainer)
        let glyph = layoutManager.glyphIndex(for: local, in: textContainer)
        guard glyph < layoutManager.numberOfGlyphs,
            layoutManager.boundingRect(forGlyphRange: NSRange(location: glyph, length: 1), in: textContainer).insetBy(
                dx: -6, dy: -6
            ).contains(local)
        else { return nil }
        let offset = layoutManager.characterIndexForGlyph(at: glyph)
        guard offset < attributedText.length else { return nil }
        return attributedText.attribute(.vipiWordID, at: offset, effectiveRange: nil) as? Int
    }
    func wordID(atWindowPoint windowPoint: CGPoint) -> Int? {
        guard let window, !isHidden, alpha > 0 else { return nil }
        let local = convert(windowPoint, from: window)
        guard bounds.insetBy(dx: -6, dy: -6).contains(local) else { return nil }
        return wordID(atLocalPoint: local)
    }
    @objc func plainWordTapped(_ gesture: UITapGestureRecognizer) {
        guard UIAccessibility.isVoiceOverRunning, gesture.state == .ended else { return }
        if let id = wordID(atLocalPoint: gesture.location(in: self)) {
            onWordActivation?(id)
        }
    }
    var onWordActivation: ((Int) -> Void)?
    func wordAccessibility(in container: UIView) -> [ImmersionAccessibilityElement] {
        var links: [ImmersionAccessibilityElement] = []
        attributedText.enumerateAttributes(in: NSRange(location: 0, length: attributedText.length)) {
            attributes, range, _ in
            guard let word = attributes[.attachment] as? ImmersionWordAttachment,
                let id = attributes[.vipiWordID] as? Int
            else { return }
            let element = ImmersionAccessibilityElement(accessibilityContainer: container)
            element.accessibilityLabel = word.displayed
            element.accessibilityIdentifier = "immersion-word-\(id)"
            element.accessibilityTraits = .link
            element.activate = { [weak self] in self?.onWordActivation?(id) }
            element.frame = { [weak self] in
                guard let self else { return .zero }
                let glyphs = layoutManager.glyphRange(forCharacterRange: range, actualCharacterRange: nil)
                let local = layoutManager.boundingRect(forGlyphRange: glyphs, in: textContainer).offsetBy(
                    dx: textContainerInset.left, dy: textContainerInset.top)
                let dx = min(0, -(44 - local.width) / 2)
                let dy = min(0, -(44 - local.height) / 2)
                return UIAccessibility.convertToScreenCoordinates(local.insetBy(dx: dx, dy: dy), in: self)
            }
            links.append(element)
        }
        return links
    }
    var lastModeFace: ImmersionTextFace?
    var lastContentIdentity = ""
    var lastShowingMeaning = false
    var lastShowingNativeScript = false
    var lastFaceFontSize: CGFloat = 0
    var lastVoicePracticeKey = ""
    var currentFaceVariants: [NSAttributedString] = []
    var otherFaceVariants: [NSAttributedString] = []
    private var preferredWidthContext = ""
    private var preferredWidth: CGFloat = 0
    private lazy var widthMeasurer: UITextView = {
        let view = UITextView(usingTextLayoutManager: false)
        view.textContainerInset = .zero
        view.textContainer.lineFragmentPadding = 0
        view.textContainer.widthTracksTextView = false
        view.textContainer.heightTracksTextView = false
        view.isScrollEnabled = false
        return view
    }()
    /// The real TextKit attachments reserve source, target and reading forms.
    /// Measure those glyph boxes under the width cap, never the current ink face.
    func preferredContentWidth(maximumWidth: CGFloat) -> CGFloat {
        let font =
            attributedText.length > 0 ? attributedText.attribute(.font, at: 0, effectiveRange: nil) as? UIFont : nil
        let context =
            "\(maximumWidth)|\(contentIdentity)|\(font?.fontDescriptor.description ?? "")|\(traitCollection.preferredContentSizeCategory.rawValue)"
        if context != preferredWidthContext {
            preferredWidthContext = context
            var widest: CGFloat = 1
            for variant in variants {
                widthMeasurer.attributedText = variant
                widthMeasurer.textContainer.size = CGSize(width: maximumWidth, height: .greatestFiniteMagnitude)
                let layout = widthMeasurer.layoutManager
                layout.ensureLayout(for: widthMeasurer.textContainer)
                layout.enumerateLineFragments(forGlyphRange: NSRange(location: 0, length: layout.numberOfGlyphs)) {
                    _, used, _, _, _ in
                    widest = max(widest, used.width)
                }
            }
            preferredWidth = min(maximumWidth, ceil(widest + 1))
        }
        return preferredWidth
    }
    func reservedSize(width: CGFloat) -> CGSize {
        let variantMetrics = variants.map { variant -> String in
            guard variant.length > 0 else { return "0:0" }
            let fontSize = (variant.attribute(.font, at: 0, effectiveRange: nil) as? UIFont)?.pointSize ?? 0
            let spacing =
                (variant.attribute(.paragraphStyle, at: 0, effectiveRange: nil) as? NSParagraphStyle)?.lineSpacing ?? 0
            return "\(fontSize):\(spacing)"
        }
        let key =
            "\(width)|\(variants.map(\.string))|\(variantMetrics)|\(traitCollection.preferredContentSizeCategory.rawValue)"
        let context =
            "\(width)|\(contentIdentity)|\(variants.first.flatMap { $0.length > 0 ? $0.attribute(.font, at: 0, effectiveRange: nil) as? UIFont : nil }?.pointSize ?? 0)"
        if context != measurementContext {
            measurementContext = context
            reserveHeight = 0
            reserveKey = ""
        }
        if reserveKey != key {
            reserveKey = key
            let currentHeight = sizeThatFits(CGSize(width: width, height: .greatestFiniteMagnitude)).height
            reserveHeight = max(
                reserveHeight,
                currentHeight,
                variants.map { variant in
                    measurer.textContainerInset = textContainerInset
                    measurer.textContainer.lineFragmentPadding = textContainer.lineFragmentPadding
                    measurer.attributedText = variant
                    return measurer.sizeThatFits(CGSize(width: width, height: .greatestFiniteMagnitude)).height
                }.max() ?? 0)
        }
        return CGSize(width: width, height: ceil(reserveHeight))
    }
}

/// UITextView exposes attachment links without names. A standard UIKit
/// accessibility container supplies readable text and named native word actions.
@MainActor final class ImmersionTextContainer: UIView {
    let textView: ImmersionNativeTextView = {
        let storage = NSTextStorage(), layout = ImmersionHighlightLayoutManager()
        storage.addLayoutManager(layout)
        let container = NSTextContainer(size: CGSize(width: 0, height: CGFloat.greatestFiniteMagnitude))
        layout.addTextContainer(container)
        return ImmersionNativeTextView(frame: .zero, textContainer: container)
    }()
    private lazy var paragraph = ImmersionAccessibilityElement(accessibilityContainer: self)
    private var accessibilityIdentity = ""
    override init(frame: CGRect) {
        super.init(frame: frame)
        isAccessibilityElement = false
        textView.accessibilityElementsHidden = true
        addSubview(textView)
    }
    required init?(coder: NSCoder) { return nil }
    private var qualificationGeometry = QualificationGeometryTracker()
    override func layoutSubviews() {
        super.layoutSubviews()
        textView.frame = bounds
        #if DEBUG
        if QualificationHooks.isFullMessageGeometryEnabled() {
            let rect = textView.convert(textView.bounds, to: nil)
            qualificationGeometry.recordParagraphGeometry(rect: rect, text: textView.attributedText.string)
        }
        #endif
    }
    func refreshAccessibility() {
        paragraph.activate = textView.onPlayMessage
        paragraph.accessibilityIdentifier = "immersionText"
        paragraph.accessibilityLabel = textView.visibleText()
        paragraph.accessibilityTraits = .staticText
        paragraph.accessibilityHint = textView.accessibilityHint
        paragraph.accessibilityCustomActions = textView.accessibilityCustomActions
        paragraph.frame = { [weak self] in
            guard let self else { return .zero }
            return UIAccessibility.convertToScreenCoordinates(textView.bounds, in: textView)
        }
        if accessibilityIdentity != textView.renderingIdentity {
            accessibilityIdentity = textView.renderingIdentity
            accessibilityElements = [paragraph] + textView.wordAccessibility(in: self)
        }
    }
}

@MainActor final class ImmersionTextViewAnchor {
    weak var textView: ImmersionNativeTextView?
    var frame = CGRect.zero
    var visibleInScroll = false
    var retainedIdentity: ImmersionRequestIdentity?
}

struct StableImmersionText: UIViewRepresentable {
    let result: ImmersionPresentation
    let revealed: Set<Int>
    let script: Bool
    let onWord: (Int) -> Void
    var textViewAnchor: ImmersionTextViewAnchor? = nil
    var onPlayMessage: (() -> Void)? = nil
    var onReport: (() -> Void)? = nil
    var fitsContentWidth = false
    var reservedSentences: [String] = []
    var sentenceIdentity: String? = nil
    var transitionFace: ImmersionTextFace?
    var incremental = false
    var baseLanguage: String? = nil
    var practiceLanguage: String? = nil
    var familiarWordIDs: Set<Int> = []
    var playingRange: NSRange?
    var playingWordID: Int?
    var playingWordRange: NSRange?
    var onMeaning: (() -> Void)? = nil
    var showingMeaning = false
    var onScript: (() -> Void)? = nil
    var onToggleLanguage: (() -> Void)? = nil
    var showingNativeScript = false
    var originalForCopy: String? = nil
    var accessibilityMessageContext: String? = nil
    var voicePracticeHighlight: ViewportActiveHighlight? = nil
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.colorScheme) private var scheme
    @Environment(\.colorSchemeContrast) private var contrast
    @Environment(\.vipiOutgoingMessage) private var outgoingMessage
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    func makeUIView(context: Context) -> ImmersionTextContainer {
        let container = ImmersionTextContainer(frame: .zero)
        let view = container.textView
        view.backgroundColor = .clear
        view.isEditable = false
        view.isSelectable = false
        view.isScrollEnabled = false
        view.textContainerInset = .zero
        view.textContainer.lineFragmentPadding = 0
        view.adjustsFontForContentSizeCategory = true
        view.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        view.accessibilityIdentifier = "immersionText"
        view.linkTextAttributes = [:]
        let tap = ImmersionPlainWordTap(target: view, action: #selector(ImmersionNativeTextView.plainWordTapped(_:)))
        tap.cancelsTouchesInView = false
        tap.delaysTouchesBegan = false
        tap.delaysTouchesEnded = false
        view.addGestureRecognizer(tap)
        return container
    }
    func updateUIView(_ container: ImmersionTextContainer, context: Context) {
        let view = container.textView
        textViewAnchor?.textView = view
        view.onWordActivation = onWord
        view.onPlayMessage = onPlayMessage
        let category = ArabicTypography.uiContentSizeCategory(for: typeSize)
        let font = UIFont.preferredFont(
            forTextStyle: .body, compatibleWith: UITraitCollection(preferredContentSizeCategory: category))
        let color = VipiPalette.uiColor(.practiceInk).resolvedColor(with: view.traitCollection)
        let bodyInk = VipiPalette.uiColor(outgoingMessage ? .outgoingInk : .ink).resolvedColor(
            with: view.traitCollection)
        let practiceFill = VipiPalette.uiColor(.practiceFill).resolvedColor(with: view.traitCollection)
        let spokenFill = VipiPalette.uiColor(.spokenFill).resolvedColor(with: view.traitCollection)
        let spokenInk = VipiPalette.uiColor(.spokenInk).resolvedColor(with: view.traitCollection)
        view.tintColor = VipiPalette.uiColor(outgoingMessage ? .outgoingFocus : .focus)
        view.contentIdentity = sentenceIdentity ?? String(describing: result)
        let vpKey =
            voicePracticeHighlight.map { vp in
                let statuses = vp.feedback.wordStatuses
                    .map { "\($0.wordIndex):\($0.text):\($0.status.rawValue)" }
                    .joined(separator: ",")
                return "\(vp.candidateID)|\(vp.feedback.tone.rawValue)|\(vp.match.matchedText)|\(statuses)"
            } ?? ""
        let identity =
            "\(view.contentIdentity)|\(revealed.sorted())|\(familiarWordIDs.sorted())|\(script)|\(baseLanguage ?? "")|\(practiceLanguage ?? "")|\(font.pointSize)|\(scheme)|\(contrast)|\(outgoingMessage)|\(String(describing:playingRange))|\(String(describing:playingWordID))|\(String(describing:playingWordRange))|\(vpKey)|"
            + Data(result.original.utf8).base64EncodedString()
        if view.renderingIdentity != identity {
            view.renderingIdentity = identity
            let current = NSMutableAttributedString(
                attributedString: render(
                    revealed: revealed, script: script, font: font, color: color, bodyInk: bodyInk,
                    practiceFill: practiceFill, spokenFill: spokenFill, spokenInk: spokenInk))
            if let vp = voicePracticeHighlight {
                Self.applyVoicePracticeHighlights(
                    to: current,
                    highlight: vp,
                    isDark: scheme == .dark,
                    contrastInk: bodyInk
                )
            }
            if let raw = playingRange {
                let trimmed = ImmersionHighlightRange.trimmedWordRange(raw, in: current.string as NSString)
                if trimmed.location != NSNotFound, trimmed.length > 0 {
                    current.addAttributes(
                        [.vipiSpokenHighlight: spokenFill, .foregroundColor: spokenInk], range: trimmed)
                }
            }
            let previous = view.lastModeFace
            let sameMessage =
                (transitionFace != nil && previous?.scope == transitionFace?.scope
                    && previous?.message == transitionFace?.message)
                || (transitionFace == nil && !view.lastContentIdentity.isEmpty
                    && view.lastContentIdentity == view.contentIdentity)
            let switched = sameMessage && previous?.mode != transitionFace?.mode
            let meaningSwitched = sameMessage && view.lastShowingMeaning != showingMeaning
            let scriptSwitched = sameMessage && view.lastShowingNativeScript != showingNativeScript
            let practiceArrived = !vpKey.isEmpty && vpKey != view.lastVoicePracticeKey
            if !sameMessage || view.lastFaceFontSize != font.pointSize {
                view.otherFaceVariants = []
            } else if switched {
                view.otherFaceVariants = view.currentFaceVariants
            }
            if !sameMessage || reduceMotion || voiceOver {
                view.layer.removeAnimation(forKey: "vipiModeFace")
            } else if (switched || meaningSwitched || scriptSwitched)
                && !view.attributedText.isEqual(to: current) && view.window != nil
            {
                // Animate the incoming ink only (200ms easeOut matching VipiMotion.inkCrossfade).
                // Blending snapshots would show two different sentences in the same glyph positions mid-switch.
                let ink = CABasicAnimation(keyPath: "opacity")
                ink.fromValue = 0.68
                ink.toValue = 1.0
                if switched {
                    let settle = CABasicAnimation(keyPath: "transform.translation.y")
                    settle.fromValue = transitionFace?.mode == .fullMessages ? 3.0 : -3.0
                    settle.toValue = 0.0
                    let arrival = CAAnimationGroup()
                    arrival.animations = [ink, settle]
                    arrival.duration = 0.20
                    arrival.timingFunction = CAMediaTimingFunction(name: .easeOut)
                    view.layer.add(arrival, forKey: "vipiModeFace")
                } else {
                    ink.duration = 0.20
                    ink.timingFunction = CAMediaTimingFunction(name: .easeOut)
                    view.layer.add(ink, forKey: "vipiModeFace")
                }
            } else if practiceArrived && view.window != nil {
                // Soft paper-and-ink marker arrival when new Voice Practice feedback paints behind words.
                let sweep = CABasicAnimation(keyPath: "opacity")
                sweep.fromValue = 0.72
                sweep.toValue = 1.0
                sweep.duration = 0.28
                sweep.timingFunction = CAMediaTimingFunction(name: .easeOut)
                view.layer.add(sweep, forKey: "vipiModeFace")
            }
            view.lastModeFace = transitionFace
            view.lastContentIdentity = view.contentIdentity
            view.lastShowingMeaning = showingMeaning
            view.lastShowingNativeScript = showingNativeScript
            view.lastFaceFontSize = font.pointSize
            view.lastVoicePracticeKey = vpKey
            applyAttributedContent(current, on: view, font: font, bodyInk: bodyInk)
            view.variants = view.currentFaceVariants + view.otherFaceVariants
            view.reserveKey = ""
        }
        view.accessibilityLabel = view.visibleText()
        view.accessibilityValue = view.visibleText()
        let actions = ChatReadingState.actionDescription(
            showingMeaning: showingMeaning, nativeScript: showingNativeScript, hasAlternateScript: onScript != nil,
            incremental: incremental)
        view.accessibilityHint = [accessibilityMessageContext, actions].compactMap { $0 }.joined(separator: ". ")
        view.accessibilityCustomActions = result.spans.map { word in
            UIAccessibilityCustomAction(name: String(localized: "Hear \(word.displayedTarget)")) { _ in
                onWord(word.id)
                return true
            }
        }
        view.accessibilityCustomActions?.append(
            UIAccessibilityCustomAction(name: String(localized: "Copy displayed message")) { [weak view] _ in
                guard let view else { return false }
                UIPasteboard.general.string = view.visibleText()
                return true
            })
        if let onMeaning {
            view.accessibilityCustomActions?.append(
                UIAccessibilityCustomAction(
                    name: showingMeaning
                        ? (incremental
                            ? String(localized: "Show practice words") : String(localized: "Show practice text"))
                        : String(localized: "Show original message")
                ) { _ in
                    onMeaning()
                    return true
                })
        }
        if let onScript {
            view.accessibilityCustomActions?.append(
                UIAccessibilityCustomAction(
                    name: showingNativeScript
                        ? String(localized: "Show transliteration") : String(localized: "Show native script")
                ) { _ in
                    onScript()
                    return true
                })
        } else if let onToggleLanguage {
            view.accessibilityCustomActions?.append(
                UIAccessibilityCustomAction(name: String(localized: "Switch detected language")) { _ in
                    onToggleLanguage()
                    return true
                })
        }
        if let originalForCopy {
            view.accessibilityCustomActions?.append(
                UIAccessibilityCustomAction(name: String(localized: "Copy original message")) { _ in
                    UIPasteboard.general.string = originalForCopy
                    return true
                })
        }
        if let onPlayMessage {
            view.accessibilityCustomActions?.append(
                UIAccessibilityCustomAction(
                    name: incremental ? String(localized: "Play practice words") : String(localized: "Play message")
                ) { _ in
                    onPlayMessage()
                    return true
                })
        }
        if let onReport {
            view.accessibilityCustomActions?.append(
                UIAccessibilityCustomAction(name: String(localized: "Report message")) { _ in
                    onReport()
                    return true
                })
        }
        container.refreshAccessibility()
    }
    func sizeThatFits(_ proposal: ProposedViewSize, uiView container: ImmersionTextContainer, context: Context)
        -> CGSize?
    {
        guard let width = proposal.width ?? (fitsContentWidth ? 520 : nil), width > 0 else { return nil }
        let fitted =
            fitsContentWidth && container.textView.attributedText.length > 0
            ? container.textView.preferredContentWidth(maximumWidth: width) : width
        return container.textView.reservedSize(width: fitted)
    }
    private func applyAttributedContent(
        _ current: NSAttributedString, on view: ImmersionNativeTextView, font: UIFont, bodyInk: UIColor
    ) {
        view.attributedText = current
        let isShallow = !result.spans.isEmpty
        let primaryDirection = ImmersionBidi.baseWritingDirection(
            for: baseLanguage, text: isShallow ? result.original : current.string,
            preferDominantLanguage: isShallow)
        view.semanticContentAttribute = primaryDirection == .rightToLeft ? .forceRightToLeft : .forceLeftToRight
        #if DEBUG
        QualificationHooks.recordNativeFace(
            showingMeaning: showingMeaning, showingNativeScript: showingNativeScript,
            original: originalForCopy ?? result.original, displayed: view.visibleText())
        #endif
        let arabicLang = ArabicTypography.preferredLanguage(primary: practiceLanguage, secondary: baseLanguage)
        view.currentFaceVariants =
            reservedSentences.isEmpty
            ? [current]
            : reservedSentences.map { sentence in
                let paragraph = NSMutableParagraphStyle()
                paragraph.lineSpacing = ArabicTypography.lineSpacing(base: 5, for: sentence, language: arabicLang)
                paragraph.baseWritingDirection = ImmersionBidi.baseWritingDirection(for: baseLanguage, text: sentence)
                let scaledSentenceFont = ArabicTypography.scaledFont(font, for: sentence, language: arabicLang)
                return NSAttributedString(
                    string: sentence,
                    attributes: [.font: scaledSentenceFont, .foregroundColor: bodyInk, .paragraphStyle: paragraph])
            }
    }

    private func render(
        revealed: Set<Int>, script: Bool, font: UIFont, color: UIColor, bodyInk: UIColor, practiceFill: UIColor,
        spokenFill: UIColor, spokenInk: UIColor
    ) -> NSAttributedString {
        let isShallow = !result.spans.isEmpty
        let arabicLang = ArabicTypography.preferredLanguage(primary: practiceLanguage, secondary: baseLanguage)
        let paragraph = NSMutableParagraphStyle()
        let baseParagraphFont =
            isShallow ? font : ArabicTypography.scaledFont(font, for: result.original, language: arabicLang)
        let hasArabicInResult = ArabicTypography.containsArabicScript(
            in: [result.original] + result.spans.flatMap { [$0.original, $0.displayedTarget, $0.translated] })
        paragraph.lineSpacing =
            hasArabicInResult ? ArabicTypography.lineSpacing(base: 5, for: "\u{0627}", language: arabicLang) : 5
        paragraph.baseWritingDirection = ImmersionBidi.baseWritingDirection(
            for: baseLanguage, text: result.original,
            preferDominantLanguage: isShallow)
        let attributes: [NSAttributedString.Key: Any] = [
            .font: baseParagraphFont, .foregroundColor: bodyInk, .paragraphStyle: paragraph
        ]
        let descriptor = font.fontDescriptor.addingAttributes([
            .traits: [UIFontDescriptor.TraitKey.weight: UIFont.Weight.semibold]
        ])
        let emphasis = UIFont(descriptor: descriptor, size: font.pointSize)
        let softDescriptor = font.fontDescriptor.addingAttributes([
            .traits: [UIFontDescriptor.TraitKey.weight: UIFont.Weight.medium]
        ])
        let softEmphasis = UIFont(descriptor: softDescriptor, size: font.pointSize)
        let text = NSMutableAttributedString(string: "")
        let original = result.original as NSString
        var cursor = 0
        func appendOriginal(_ range: NSRange) {
            var style = attributes
            style[.vipiOriginalRange] = NSValue(range: range)
            text.append(NSAttributedString(string: original.substring(with: range), attributes: style))
        }
        for word in result.spans {
            if word.range.location > cursor {
                appendOriginal(NSRange(location: cursor, length: word.range.location - cursor))
            }
            let familiar = familiarWordIDs.contains(word.id)
            let wordScript = familiar ? !script : script
            let copyRun = ImmersionCopyText.run(
                for: word, in: result, showingOriginal: revealed.contains(word.id), script: wordScript)
            let value = copyRun.text
            let drawFont = familiar ? softEmphasis : emphasis
            let wordFill = familiar ? practiceFill.withAlphaComponent(0.28) : practiceFill
            var style = attributes
            style[.font] = emphasis
            style[.foregroundColor] = color
            style[.vipiOriginalRange] = NSValue(range: word.range)
            style[.vipiWordID] = word.id
            let suffix = original.substring(from: NSMaxRange(word.range)).prefix {
                ".,!?;:…؟。！？；，、)]}’”\"".contains($0)
            }.prefix(8)
            let trailing =
                suffix.isEmpty ? 0 : ceil((String(suffix) as NSString).size(withAttributes: [.font: font]).width) + 1
            let showingOriginalWord = revealed.contains(word.id)
            let wordLanguage = showingOriginalWord ? baseLanguage : (wordScript ? practiceLanguage : nil)
            let allForms = [word.original, word.displayedTarget, word.translated]
            let displayScale = ArabicTypography.opticalFontScale(for: value, language: wordLanguage ?? arabicLang)
            let measureScale = ArabicTypography.maxOpticalFontScale(for: allForms, language: wordLanguage ?? arabicLang)
            let extraPad = ArabicTypography.extraPillVerticalPadding(
                for: allForms, language: wordLanguage ?? arabicLang)
            let attachment = ImmersionWordAttachment(
                displayed: value, forms: allForms,
                font: ArabicTypography.scaledFont(drawFont, scale: displayScale),
                measureFont: ArabicTypography.scaledFont(emphasis, scale: measureScale),
                ink: color, trailingWidth: trailing,
                copySlotID: word.id, copyShowsOriginal: showingOriginalWord, copyRun: copyRun,
                fill: wordFill, spokenFill: spokenFill, spokenInk: spokenInk,
                writingDirection: ImmersionBidi.baseWritingDirection(for: wordLanguage, text: value),
                extraVerticalPadding: extraPad)
            if playingWordID == word.id {
                attachment.playingRange = playingWordRange ?? NSRange(location: 0, length: value.utf16.count)
            }
            let token = NSMutableAttributedString(attachment: attachment)
            token.addAttributes(style, range: NSRange(location: 0, length: token.length))
            ImmersionBidi.appendIsolatedToken(
                token, to: text, attributes: attributes,
                baseLanguage: baseLanguage, practiceLanguage: practiceLanguage, value: value)
            cursor = NSMaxRange(word.range)
        }
        if cursor < original.length { appendOriginal(NSRange(location: cursor, length: original.length - cursor)) }
        return text
    }

    private static func applyVoicePracticeHighlights(
        to target: NSMutableAttributedString,
        highlight: ViewportActiveHighlight,
        isDark: Bool,
        contrastInk: UIColor
    ) {
        let feedback = highlight.feedback
        guard feedback.tone != .retryQuiet else { return }
        let full = target.string as NSString
        guard full.length > 0 else { return }
        let accompaniesPolish =
            feedback.tone == .polishOne || feedback.wordStatuses.contains { $0.status == .polish }
        let words = feedback.wordStatuses.filter { $0.status != .neutral }

        applyVoicePracticeAttachments(
            to: target, words: words, feedback: feedback,
            isDark: isDark, accompaniesPolish: accompaniesPolish
        )

        guard !words.isEmpty else {
            let rawRange = full.range(of: highlight.match.matchedText, options: [.caseInsensitive])
            let baseRange = rawRange.location != NSNotFound ? rawRange : NSRange(location: 0, length: full.length)
            let trimmed = ImmersionHighlightRange.trimmedWordRange(baseRange, in: full)
            guard trimmed.location != NSNotFound, trimmed.length > 0 else { return }
            let status: PronunciationV3Core.WordVisualStatus = feedback.tone == .polishOne ? .polish : .clear
            target.addAttribute(
                .vipiVoicePracticeHighlight,
                value: VoicePracticeInlineHighlight(
                    status: status,
                    seed: HandmadeHighlighterRenderer.stableHash(full.substring(with: trimmed), index: 0),
                    isDark: isDark,
                    accompaniesPolish: accompaniesPolish
                ),
                range: trimmed
            )
            target.addAttribute(.foregroundColor, value: contrastInk, range: trimmed)
            return
        }

        let matched = matchVoicePracticeWords(in: full, words: words)
        applyMergedVoicePracticeRuns(
            to: target, full: full, matched: matched,
            isDark: isDark, accompaniesPolish: accompaniesPolish, contrastInk: contrastInk
        )
    }

    private static func applyVoicePracticeAttachments(
        to target: NSMutableAttributedString,
        words: [PronunciationV3Core.WordFeedback],
        feedback: PronunciationV3Core.CoachFeedback,
        isDark: Bool,
        accompaniesPolish: Bool
    ) {
        let trimSet = CharacterSet.punctuationCharacters.union(.whitespacesAndNewlines)
        let statusByNormalized: [String: (PronunciationV3Core.WordVisualStatus, Int)] = Dictionary(
            uniqueKeysWithValues: words.enumerated().compactMap { offset, entry in
                let key = entry.text.trimmingCharacters(in: trimSet).lowercased()
                return key.isEmpty ? nil : (key, (entry.status, offset))
            }
        )
        let fallbackStatus: PronunciationV3Core.WordVisualStatus =
            feedback.tone == .polishOne ? .polish : .clear
        target.enumerateAttribute(.attachment, in: NSRange(location: 0, length: target.length)) { value, _, _ in
            guard let attachment = value as? ImmersionWordAttachment else { return }
            let key = attachment.displayed.trimmingCharacters(in: trimSet).lowercased()
            if let (status, idx) = statusByNormalized[key] {
                attachment.voicePracticeHighlight = VoicePracticeInlineHighlight(
                    status: status,
                    seed: HandmadeHighlighterRenderer.stableHash(key, index: idx),
                    isDark: isDark,
                    accompaniesPolish: accompaniesPolish
                )
            } else if words.isEmpty {
                attachment.voicePracticeHighlight = VoicePracticeInlineHighlight(
                    status: fallbackStatus,
                    seed: HandmadeHighlighterRenderer.stableHash(key, index: 0),
                    isDark: isDark,
                    accompaniesPolish: accompaniesPolish
                )
            }
        }
    }

    private static func matchVoicePracticeWords(
        in full: NSString,
        words: [PronunciationV3Core.WordFeedback]
    ) -> [(range: NSRange, status: PronunciationV3Core.WordVisualStatus, text: String, index: Int)] {
        var cursor = 0
        var matched: [(range: NSRange, status: PronunciationV3Core.WordVisualStatus, text: String, index: Int)] = []
        for (idx, word) in words.enumerated() {
            let rawToken = word.text as NSString
            let trimmedTokenRange = ImmersionHighlightRange.trimmedWordRange(
                NSRange(location: 0, length: rawToken.length), in: rawToken
            )
            let query =
                trimmedTokenRange.location != NSNotFound
                ? rawToken.substring(with: trimmedTokenRange)
                : word.text
            guard !query.isEmpty, cursor < full.length else { continue }
            let searchRange = NSRange(location: cursor, length: full.length - cursor)
            var found = full.range(of: query, options: [.caseInsensitive], range: searchRange)
            if found.location == NSNotFound {
                found = full.range(of: query, options: [.caseInsensitive, .diacriticInsensitive], range: searchRange)
            }
            guard found.location != NSNotFound else { continue }
            cursor = NSMaxRange(found)
            let trimmedFound = ImmersionHighlightRange.trimmedWordRange(found, in: full)
            guard trimmedFound.location != NSNotFound, trimmedFound.length > 0 else { continue }
            matched.append((range: trimmedFound, status: word.status, text: query, index: idx))
        }
        return matched
    }

    private static func applyMergedVoicePracticeRuns(
        to target: NSMutableAttributedString,
        full: NSString,
        matched: [(range: NSRange, status: PronunciationV3Core.WordVisualStatus, text: String, index: Int)],
        isDark: Bool,
        accompaniesPolish: Bool,
        contrastInk: UIColor
    ) {
        let connectorSet = CharacterSet.whitespacesAndNewlines.union(.punctuationCharacters)
        var i = 0
        while i < matched.count {
            let item = matched[i]
            if item.status == .polish {
                target.addAttribute(
                    .vipiVoicePracticeHighlight,
                    value: VoicePracticeInlineHighlight(
                        status: .polish,
                        seed: HandmadeHighlighterRenderer.stableHash(item.text, index: item.index),
                        isDark: isDark,
                        accompaniesPolish: true
                    ),
                    range: item.range
                )
                target.addAttribute(.foregroundColor, value: contrastInk, range: item.range)
                i += 1
                continue
            }
            var endRange = item.range
            var j = i + 1
            while j < matched.count, matched[j].status == .clear {
                let gapStart = NSMaxRange(endRange)
                let gapLen = matched[j].range.location - gapStart
                guard gapLen >= 0, gapStart + gapLen <= full.length else { break }
                let gap = full.substring(with: NSRange(location: gapStart, length: gapLen))
                guard gap.unicodeScalars.allSatisfy({ connectorSet.contains($0) }) else { break }
                endRange = NSUnionRange(endRange, matched[j].range)
                j += 1
            }
            let mergedText = full.substring(with: endRange)
            target.addAttribute(
                .vipiVoicePracticeHighlight,
                value: VoicePracticeInlineHighlight(
                    status: .clear,
                    seed: HandmadeHighlighterRenderer.stableHash(mergedText, index: item.index),
                    isDark: isDark,
                    accompaniesPolish: accompaniesPolish
                ),
                range: endRange
            )
            target.addAttribute(.foregroundColor, value: contrastInk, range: endRange)
            i = j
        }
    }
}
