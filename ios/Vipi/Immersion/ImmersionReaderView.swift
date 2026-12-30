import SwiftUI
import UIKit
import VipiCore

/// Extracted Native Reader View for Deep immersion inside Vipi's Hybrid Browser.
/// Uses `ScrollView` + `LazyVStack` in Vipi's Guava/ink palette with zero-CLS
/// Hold-to-Reveal height reservation and zero text clipping.
struct ImmersionReaderView: View {
    let article: BrowserReaderArticle
    let model: ImmersionBrowserModel

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var karaokeModel = ReaderKaraokeModel()

    var body: some View {
        ZStack(alignment: .top) {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 18) {
                    articleHeader
                    Divider().overlay(VipiDesign.separator)
                    ForEach(article.paragraphs) { paragraph in
                        ReaderParagraphRow(
                            paragraph: paragraph,
                            translatedText: model.readerParagraphTranslations[paragraph.id],
                            showingOriginal: model.readerRevealingOriginal
                        )
                        .viewportSpeechCandidate(
                            id: "reader:\(paragraph.id)",
                            text: model.readerParagraphTranslations[paragraph.id] ?? paragraph.text,
                            language: model.targetLanguage,
                            sourceKind: .readerParagraph
                        )
                        .onScrollVisibilityChange(threshold: 0.1) { visible in
                            model.setReaderParagraphVisible(paragraph.id, visible: visible)
                            if visible {
                                model.prioritizeReaderParagraph(paragraph)
                            }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.top, 20)
                .padding(.bottom, 48)
                .frame(maxWidth: VipiDesign.conversationWidth, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .background(VipiDesign.canvas)
            .background {
                ReaderHoldRevealSurface { revealing in
                    if model.readerRevealingOriginal != revealing {
                        if revealing {
                            VipiHaptics.immersionRevealHold()
                        }
                        model.readerRevealingOriginal = revealing
                    }
                }
            }
            .onScrollPhaseChange { _, phase in
                if phase.isScrolling, model.readerRevealingOriginal {
                    model.readerRevealingOriginal = false
                }
            }
            .accessibilityAction(
                named: Text(model.readerRevealingOriginal ? "Show translation" : "Show original")
            ) {
                model.readerRevealingOriginal.toggle()
            }

            if model.readerRevealingOriginal && !karaokeModel.isActive {
                HStack(spacing: 6) {
                    Image(systemName: "eye")
                        .font(.caption.weight(.semibold))
                    Text("Original")
                        .font(.caption.weight(.semibold))
                }
                .foregroundStyle(VipiDesign.ink)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(VipiDesign.surface, in: Capsule())
                .overlay(Capsule().strokeBorder(VipiDesign.separator, lineWidth: 1))
                .shadow(color: .black.opacity(0.08), radius: 6, y: 2)
                .padding(.top, 10)
                .allowsHitTesting(false)
                .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.94)))
            }

            if karaokeModel.isActive {
                VStack(spacing: 0) {
                    Spacer(minLength: 0)
                    ReaderKaraokeBanner(
                        model: karaokeModel,
                        hasNextParagraph: karaokeModel.paragraphIndex + 1 < article.paragraphs.count,
                        onNextParagraph: {
                            let nextIdx = karaokeModel.paragraphIndex + 1
                            guard nextIdx < article.paragraphs.count else { return }
                            let nextPara = article.paragraphs[nextIdx]
                            let text = model.readerParagraphTranslations[nextPara.id] ?? nextPara.text
                            karaokeModel.start(paragraphText: text, index: nextIdx)
                        },
                        onClose: { karaokeModel.stop() }
                    )
                    .padding(.horizontal, 16)
                    .padding(.bottom, 14)
                }
                .transition(.opacity)
            }
        }
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: model.readerRevealingOriginal)
    }

    private var articleHeader: some View {
        VStack(alignment: .leading, spacing: 10) {
            let eyebrow = article.siteName.isEmpty ? model.displayHost : article.siteName
            if !eyebrow.isEmpty {
                Text(eyebrow)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .textCase(.uppercase)
                    .tracking(0.5)
            }
            if !article.title.isEmpty {
                ReaderZeroShiftText(
                    original: article.title,
                    translated: model.readerTranslatedTitle,
                    showingOriginal: model.readerRevealingOriginal,
                    textStyle: .title2,
                    weight: .bold,
                    lineSpacing: 3,
                    primaryInk: VipiDesign.ink
                )
                .accessibilityAddTraits(.isHeader)
            }
            if !article.byline.isEmpty {
                Text(article.byline)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            HStack(spacing: 8) {
                if model.isReaderTranslating && model.readerTranslatedCount < model.readerTotalCount {
                    Text(
                        "Translating on device · \(model.readerTranslatedCount)/\(model.readerTotalCount)"
                    )
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                } else if !model.modelNotReady && model.readerTotalCount > 0 && model.readerTranslatedCount == 0
                    && model.readerTranslatedTitle == nil
                {
                    Text("Translation isn’t available right now.")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                } else {
                    Text("Hold anywhere to reveal original")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                }
                Spacer(minLength: 8)
                if !article.paragraphs.isEmpty {
                    ReaderKaraokeHeaderButton(isActive: karaokeModel.isActive) {
                        if karaokeModel.isActive {
                            karaokeModel.stop()
                        } else if let first = article.paragraphs.first {
                            let text = model.readerParagraphTranslations[first.id] ?? first.text
                            karaokeModel.start(paragraphText: text, index: 0)
                        }
                    }
                }
            }
        }
    }
}

private struct ReaderParagraphRow: View {
    let paragraph: BrowserReaderParagraph
    let translatedText: String?
    let showingOriginal: Bool

    var body: some View {
        switch paragraph.kind {
        case .heading:
            ReaderZeroShiftText(
                original: paragraph.text,
                translated: translatedText,
                showingOriginal: showingOriginal,
                textStyle: .title3,
                weight: .semibold,
                lineSpacing: 3,
                primaryInk: VipiDesign.ink
            )
            .padding(.top, 8)
            .accessibilityAddTraits(.isHeader)

        case .quote:
            HStack(alignment: .top, spacing: 12) {
                RoundedRectangle(cornerRadius: 2)
                    .fill(VipiDesign.accent.opacity(0.65))
                    .frame(width: 3)
                ReaderZeroShiftText(
                    original: paragraph.text,
                    translated: translatedText,
                    showingOriginal: showingOriginal,
                    textStyle: .body,
                    italic: true,
                    lineSpacing: 5,
                    primaryInk: VipiDesign.ink
                )
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(VipiDesign.separator, lineWidth: 1))

        case .listItem:
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text("•")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .accessibilityHidden(true)
                ReaderZeroShiftText(
                    original: paragraph.text,
                    translated: translatedText,
                    showingOriginal: showingOriginal,
                    textStyle: .body,
                    lineSpacing: 5,
                    primaryInk: VipiDesign.ink
                )
            }

        case .paragraph:
            ReaderZeroShiftText(
                original: paragraph.text,
                translated: translatedText,
                showingOriginal: showingOriginal,
                textStyle: .body,
                lineSpacing: 5,
                primaryInk: VipiDesign.ink
            )
        }
    }
}

/// Reserves `max(height(original), height(translated))` in a single `ZStack` so
/// Hold-to-Reveal crossfades in place with literally 0 CLS and zero text clipping.
private struct ReaderZeroShiftText: View {
    let original: String
    let translated: String?
    let showingOriginal: Bool
    let textStyle: UIFont.TextStyle
    var weight: UIFont.Weight = .regular
    var italic = false
    let lineSpacing: CGFloat
    let primaryInk: Color

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var karaokeModel = ReaderKaraokeModel()
    @Environment(\.dynamicTypeSize) private var typeSize

    private var activeText: String {
        showingOriginal ? original : (translated ?? original)
    }

    private func layerFont(for value: String) -> Font {
        ArabicTypography.dynamicFont(
            textStyle: textStyle, weight: weight, italic: italic, typeSize: typeSize, for: value)
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            Text(verbatim: original)
                .font(layerFont(for: original))
                .lineSpacing(ArabicTypography.lineSpacing(base: lineSpacing, for: original))
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .opacity(0)
                .accessibilityHidden(true)
            if let translated {
                Text(verbatim: translated)
                    .font(layerFont(for: translated))
                    .lineSpacing(ArabicTypography.lineSpacing(base: lineSpacing, for: translated))
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .opacity(0)
                    .accessibilityHidden(true)
            }
            Text(verbatim: activeText)
                .font(layerFont(for: activeText))
                .lineSpacing(ArabicTypography.lineSpacing(base: lineSpacing, for: activeText))
                .foregroundStyle(showingOriginal ? VipiDesign.secondary : primaryInk)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentTransition(.opacity)
                .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: activeText)
        }
    }
}

/// Scoped UIKit long-press recognizer for Hold-to-Reveal inside the Native Reader
/// scroll region. Never blocks vertical scrolling, never steals chrome taps, and
/// releases immediately on lift, cancel, or scroll.
private struct ReaderHoldRevealSurface: UIViewRepresentable {
    let onRevealChanged: @MainActor (Bool) -> Void

    func makeUIView(context: Context) -> CaptureView {
        CaptureView(onRevealChanged: onRevealChanged)
    }

    func updateUIView(_ uiView: CaptureView, context: Context) {
        uiView.onRevealChanged = onRevealChanged
    }

    static func dismantleUIView(_ uiView: CaptureView, coordinator: ()) {
        uiView.detach()
    }

    @MainActor final class CaptureView: UIView, UIGestureRecognizerDelegate {
        var onRevealChanged: @MainActor (Bool) -> Void
        private weak var installedWindow: UIWindow?
        private lazy var holdRecognizer = UILongPressGestureRecognizer(target: self, action: #selector(handleHold(_:)))

        init(onRevealChanged: @escaping @MainActor (Bool) -> Void) {
            self.onRevealChanged = onRevealChanged
            super.init(frame: .zero)
            isUserInteractionEnabled = false
        }

        required init?(coder: NSCoder) { fatalError("Not a storyboard view") }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            detach()
            guard let window else { return }
            holdRecognizer.minimumPressDuration = 0.32
            holdRecognizer.allowableMovement = 10
            holdRecognizer.cancelsTouchesInView = false
            holdRecognizer.delegate = self
            window.addGestureRecognizer(holdRecognizer)
            installedWindow = window
        }

        func detach() {
            installedWindow?.removeGestureRecognizer(holdRecognizer)
            installedWindow = nil
            onRevealChanged(false)
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard !UIAccessibility.isVoiceOverRunning,
                let window = installedWindow, !isHidden, alpha > 0, bounds.width > 0, bounds.height > 0,
                convert(bounds, to: window).contains(touch.location(in: window))
            else { return false }
            var candidate = touch.view
            while let view = candidate {
                if view is UIControl
                    || (view.isAccessibilityElement && view.accessibilityTraits.contains(.button))
                    || view is UINavigationBar || view is UIToolbar
                {
                    return false
                }
                candidate = view.superview
            }
            return true
        }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            true
        }

        @objc private func handleHold(_ gesture: UILongPressGestureRecognizer) {
            switch gesture.state {
            case .began:
                onRevealChanged(true)
            case .ended, .cancelled, .failed:
                onRevealChanged(false)
            default:
                break
            }
        }
    }
}
