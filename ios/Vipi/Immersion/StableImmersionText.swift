import SwiftUI
import CryptoKit
import UIKit
import VipiCore

private extension NSAttributedString.Key {
    static let vipiOriginalRange = NSAttributedString.Key("co.fallsoft.vipi.original-range")
    static let vipiWordID = NSAttributedString.Key("co.fallsoft.vipi.word-id")
    static let vipiSpokenHighlight = NSAttributedString.Key("co.fallsoft.vipi.spoken-highlight")
}

enum ImmersionHighlightRange {
    private static let edgeTrimCharacters: CharacterSet = CharacterSet.punctuationCharacters
        .union(.whitespacesAndNewlines)
        .union(.symbols)

    /// Trims leading and trailing punctuation/whitespace so karaoke highlights wrap only the spoken word
    /// (e.g. `"¡Sí,"` -> `"Sí"`), never bleeding onto adjacent `¡`, `¿`, `,`, `.`, `?`, or `!`.
    static func trimmedWordRange(_ range: NSRange, in text: NSString) -> NSRange {
        guard range.location >= 0, range.length > 0, NSMaxRange(range) <= text.length else {
            return NSRange(location: NSNotFound, length: 0)
        }
        var start = range.location
        var end = NSMaxRange(range)
        while start < end {
            let seq = text.rangeOfComposedCharacterSequence(at: start)
            if text.substring(with: seq).unicodeScalars.allSatisfy({ edgeTrimCharacters.contains($0) }) {
                start = NSMaxRange(seq)
            } else {
                break
            }
        }
        while end > start {
            let seq = text.rangeOfComposedCharacterSequence(at: end - 1)
            if text.substring(with: seq).unicodeScalars.allSatisfy({ edgeTrimCharacters.contains($0) }) {
                end = seq.location
            } else {
                break
            }
        }
        return end > start ? NSRange(location: start, length: end - start) : NSRange(location: NSNotFound, length: 0)
    }
}

private final class ImmersionHighlightLayoutManager: NSLayoutManager {
    override func drawBackground(forGlyphRange glyphsToShow: NSRange, at origin: CGPoint) {
        super.drawBackground(forGlyphRange: glyphsToShow, at: origin)
        guard let storage = textStorage, let container = textContainers.first,
            let ctx = UIGraphicsGetCurrentContext()
        else { return }
        let full = storage.string as NSString
        let charRange = characterRange(forGlyphRange: glyphsToShow, actualGlyphRange: nil)
        storage.enumerateAttribute(.vipiSpokenHighlight, in: charRange, options: []) { value, range, _ in
            guard let fill = value as? UIColor else { return }
            let leadPad: CGFloat = {
                guard range.location > 0 else { return 2.0 }
                let prev = full.substring(with: full.rangeOfComposedCharacterSequence(at: range.location - 1))
                return prev.unicodeScalars.allSatisfy({ CharacterSet.whitespacesAndNewlines.contains($0) }) ? 2.0 : 0.5
            }()
            let trailPad: CGFloat = {
                let after = NSMaxRange(range)
                guard after < full.length else { return 2.0 }
                let next = full.substring(with: full.rangeOfComposedCharacterSequence(at: after))
                return next.unicodeScalars.allSatisfy({ CharacterSet.whitespacesAndNewlines.contains($0) }) ? 2.0 : 0.5
            }()
            let highlightGlyphs = glyphRange(forCharacterRange: range, actualCharacterRange: nil)
            enumerateEnclosingRects(
                forGlyphRange: highlightGlyphs,
                withinSelectedGlyphRange: NSRange(location: NSNotFound, length: 0),
                in: container
            ) { rect, _ in
                let pill = CGRect(
                    x: rect.minX + origin.x - leadPad,
                    y: rect.minY + origin.y - 1.0,
                    width: rect.width + leadPad + trailPad,
                    height: rect.height + 2.0
                )
                ctx.saveGState()
                fill.setFill()
                UIBezierPath(roundedRect: pill, cornerRadius: 5).fill()
                ctx.restoreGState()
            }
        }
    }
}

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
    var playingRange: NSRange?
    @MainActor init(
        displayed: String, forms: [String], font: UIFont, measureFont: UIFont? = nil, ink: UIColor,
        trailingWidth: CGFloat = 0, copySlotID: Int? = nil, copyShowsOriginal: Bool = true,
        copyRun: ImmersionCopyRun? = nil, fill: UIColor? = nil, spokenFill: UIColor? = nil, spokenInk: UIColor? = nil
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
        super.init(data: nil, ofType: nil)
        accessibilityLabel = displayed
    }
    required init?(coder: NSCoder) { return nil }
    private var attributes: [NSAttributedString.Key: Any] {
        let paragraph = NSMutableParagraphStyle()
        paragraph.alignment = .center
        paragraph.lineBreakMode = .byWordWrapping
        return [.font: font, .foregroundColor: ink, .paragraphStyle: paragraph]
    }
    private var measureAttributes: [NSAttributedString.Key: Any] {
        let paragraph = NSMutableParagraphStyle()
        paragraph.alignment = .center
        paragraph.lineBreakMode = .byWordWrapping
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
        return CGRect(x: 0, y: measureFont.descender - 2, width: width, height: ceil(height) + 4)
    }
    override func image(forBounds bounds: CGRect, textContainer: NSTextContainer?, characterIndex charIndex: Int)
        -> UIImage?
    {
        guard bounds.width > 0, bounds.height > 0 else { return nil }
        return UIGraphicsImageRenderer(size: bounds.size).image { _ in
            let trimmed: NSRange? = playingRange.flatMap { raw in
                let t = ImmersionHighlightRange.trimmedWordRange(raw, in: displayed as NSString)
                return t.location != NSNotFound && t.length > 0 ? t : nil
            }
            let pillActive = trimmed != nil
            (pillActive ? spokenFill : fill).setFill()
            UIBezierPath(roundedRect: CGRect(origin: .zero, size: bounds.size), cornerRadius: 6).fill()
            var drawAttributes = attributes
            if pillActive {
                drawAttributes[.foregroundColor] = spokenInk
            }
            let text = NSAttributedString(string: displayed, attributes: drawAttributes)
            text.draw(
                with: CGRect(x: 4, y: 2, width: max(1, bounds.width - 8), height: bounds.height - 4),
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
                runs.append(.init(text: (selected.string as NSString).substring(with: part)))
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
                return UIAccessibility.convertToScreenCoordinates(local, in: self)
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
        let key =
            "\(width)|\(variants.map(\.string))|\(variants.map { $0.length > 0 ? ($0.attribute(.font, at: 0, effectiveRange: nil) as? UIFont)?.pointSize ?? 0 : 0 })|\(traitCollection.preferredContentSizeCategory.rawValue)"
        let context =
            "\(width)|\(contentIdentity)|\(variants.first.flatMap { $0.length > 0 ? $0.attribute(.font, at: 0, effectiveRange: nil) as? UIFont : nil }?.pointSize ?? 0)"
        if context != measurementContext {
            measurementContext = context
            reserveHeight = 0
            reserveKey = ""
        }
        if reserveKey != key {
            reserveKey = key
            reserveHeight = max(
                reserveHeight,
                variants.map { variant in
                    measurer.attributedText = variant
                    return measurer.sizeThatFits(CGSize(width: width, height: .greatestFiniteMagnitude)).height
                }.max() ?? 0)
        }
        return CGSize(
            width: width,
            height: ceil(
                max(reserveHeight, sizeThatFits(CGSize(width: width, height: .greatestFiniteMagnitude)).height)))
    }
}

/// UITextView exposes attachment links without names. A standard UIKit
/// accessibility container supplies readable text and named native word actions.
struct ImmersionTextFace: Equatable {
    let scope: UUID
    let message: String
    let mode: ImmersionMode
}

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
        qualificationGeometry.recordParagraphGeometry(for: textView)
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
        let category: UIContentSizeCategory
        switch typeSize {
        case .xSmall: category = .extraSmall
        case .small: category = .small
        case .medium: category = .medium
        case .large: category = .large
        case .xLarge: category = .extraLarge
        case .xxLarge: category = .extraExtraLarge
        case .xxxLarge: category = .extraExtraExtraLarge
        case .accessibility1: category = .accessibilityMedium
        case .accessibility2: category = .accessibilityLarge
        case .accessibility3: category = .accessibilityExtraLarge
        case .accessibility4: category = .accessibilityExtraExtraLarge
        default: category = .accessibilityExtraExtraExtraLarge
        }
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
        let identity =
            "\(view.contentIdentity)|\(revealed.sorted())|\(familiarWordIDs.sorted())|\(script)|\(font.pointSize)|\(scheme)|\(contrast)|\(outgoingMessage)|\(String(describing:playingRange))|\(String(describing:playingWordID))|\(String(describing:playingWordRange))|"
            + Data(result.original.utf8).base64EncodedString()
        if view.renderingIdentity != identity {
            view.renderingIdentity = identity
            let current = NSMutableAttributedString(
                attributedString: render(
                    revealed: revealed, script: script, font: font, color: color, bodyInk: bodyInk,
                    practiceFill: practiceFill, spokenFill: spokenFill, spokenInk: spokenInk))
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
            }
            view.lastModeFace = transitionFace
            view.lastContentIdentity = view.contentIdentity
            view.lastShowingMeaning = showingMeaning
            view.lastShowingNativeScript = showingNativeScript
            view.lastFaceFontSize = font.pointSize
            view.attributedText = current
            LiveImmersionQualification.recordNativeFace(
                showingMeaning: showingMeaning, showingNativeScript: showingNativeScript,
                original: originalForCopy ?? result.original, displayed: view.visibleText())
            view.currentFaceVariants =
                reservedSentences.isEmpty
                ? [current]
                : reservedSentences.map { sentence in
                    let paragraph = NSMutableParagraphStyle()
                    paragraph.lineSpacing = 5
                    paragraph.baseWritingDirection = .natural
                    return NSAttributedString(
                        string: sentence,
                        attributes: [.font: font, .foregroundColor: bodyInk, .paragraphStyle: paragraph])
                }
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
    private func render(
        revealed: Set<Int>, script: Bool, font: UIFont, color: UIColor, bodyInk: UIColor, practiceFill: UIColor,
        spokenFill: UIColor, spokenInk: UIColor
    ) -> NSAttributedString {
        let paragraph = NSMutableParagraphStyle()
        paragraph.lineSpacing = 5
        paragraph.baseWritingDirection = .natural
        let attributes: [NSAttributedString.Key: Any] = [
            .font: font, .foregroundColor: bodyInk, .paragraphStyle: paragraph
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
            let attachment = ImmersionWordAttachment(
                displayed: value, forms: [word.original, word.displayedTarget, word.translated], font: drawFont,
                measureFont: emphasis, ink: color, trailingWidth: trailing,
                copySlotID: word.id, copyShowsOriginal: revealed.contains(word.id), copyRun: copyRun,
                fill: wordFill, spokenFill: spokenFill, spokenInk: spokenInk)
            if playingWordID == word.id {
                attachment.playingRange = playingWordRange ?? NSRange(location: 0, length: value.utf16.count)
            }
            let token = NSMutableAttributedString(attachment: attachment)
            token.addAttributes(style, range: NSRange(location: 0, length: token.length))
            text.append(token)
            cursor = NSMaxRange(word.range)
        }
        if cursor < original.length { appendOriginal(NSRange(location: cursor, length: original.length - cursor)) }
        return text
    }
}
