import SwiftUI

struct OnboardingHeroChatCard: View {
    var compact = false
    var isPeeking = false
    var onTogglePeek: (() -> Void)? = nil
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var mayaMessage: String {
        if isPeeking {
            return String(
                localized:
                    "Wait — did you actually make it onto the last train? I saved you some warm dinner."
            )
        }
        return String(
            localized:
                "Espera, ¿de verdad alcanzaste el último tren? Te guardé cena caliente."
        )
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(verbatim: "Maya")
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(VipiDesign.secondary)
                    Text(isPeeking ? "Original" : "Deep · Spanish")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                }
                .padding(.leading, 4)
                Text(mayaMessage)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(VipiDesign.incomingBubble, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .animation(reduceMotion ? nil : .easeInOut(duration: 0.16), value: isPeeking)

            Text("Barely made it! Still catching my breath — see you in ten minutes.")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.messageInk(true))
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(VipiDesign.outgoingBubble, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .frame(maxWidth: .infinity, alignment: .trailing)

            Label {
                Text("Hold anywhere to peek · End-to-end encrypted")
                    .fixedSize(horizontal: false, vertical: true)
            } icon: {
                Image(systemName: "lock.fill")
                    .font(.caption2)
                    .accessibilityHidden(true)
            }
            .font(.caption)
            .foregroundStyle(VipiDesign.secondary)
            .padding(.top, 2)
        }
        .padding(compact ? 10 : 14)
        .background(VipiDesign.surface.opacity(0.92), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(VipiDesign.outline.opacity(0.28), lineWidth: 1)
        )
        .accessibilityElement(children: .combine)
        .accessibilityHint("Hold anywhere to peek · End-to-end encrypted")
        .accessibilityAction(named: isPeeking ? "Show target language" : "Peek original") {
            onTogglePeek?()
        }
        .accessibilityIdentifier("mambo-hero-chat")
    }
}
