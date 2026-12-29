import SwiftUI
import VipiCore

/// Calm, non-judgmental inline phrasing suggestion card rendered beneath a learner's message when
/// a trusted friend shares an opt-in E2EE gentle recast (`$0` server cost, zero red X's).
struct GentleRecastDiffChip: View {
    let originalText: String
    let recast: StoredGentleRecast
    var onPractice: ((String) -> Void)? = nil
    let onDismiss: () -> Void

    private var diffText: AttributedString {
        let spans = GentleRecastCore.computeDiffSpans(
            original: originalText,
            suggested: recast.suggestedText
        )
        var out = AttributedString()
        for (idx, span) in spans.enumerated() {
            if idx > 0 { out.append(AttributedString(" ")) }
            switch span.kind {
            case .equal:
                var piece = AttributedString(span.text)
                piece.foregroundColor = VipiDesign.ink
                out.append(piece)
            case .removed:
                var piece = AttributedString(span.text)
                piece.foregroundColor = VipiDesign.secondary.opacity(0.62)
                piece.strikethroughStyle = .single
                out.append(piece)
            case .suggested:
                var piece = AttributedString(" \(span.text) ")
                piece.foregroundColor = VipiDesign.accent
                piece.inlinePresentationIntent = .stronglyEmphasized
                piece.backgroundColor = VipiDesign.accent.opacity(0.14)
                out.append(piece)
            }
        }
        return out
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Image(systemName: "wand.and.stars")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                Text("Gentle phrasing tip")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                Spacer(minLength: 8)
                Button(action: onDismiss) {
                    Image(systemName: "xmark")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(width: 28, height: 28)
                }
                .accessibilityLabel("Dismiss tip")
                .accessibilityIdentifier("gentle-recast-dismiss")
            }

            Text(diffText)
                .font(.subheadline)
                .fixedSize(horizontal: false, vertical: true)

            if let note = recast.note, !note.isEmpty {
                Text(verbatim: note)
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            if let onPractice {
                HStack {
                    Spacer(minLength: 0)
                    Button("Practice") {
                        onPractice(recast.suggestedText)
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .accessibilityIdentifier("gentle-recast-practice")
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(VipiDesign.separator, lineWidth: 1)
        )
        .accessibilityIdentifier("gentle-recast-diff-chip")
    }
}
