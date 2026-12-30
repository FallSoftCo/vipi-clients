import SwiftUI
import VipiCore

/// Toggles a peer in Alone time reachability exceptions while enforcing trusted-peer verification
/// and the `<= 2` VIP cap through `AloneTimeLocalStore.configureVipPeers(_:)`.
@MainActor
@discardableResult
func toggleQuietTimeExceptionPeer(
    store: AloneTimeLocalStore,
    peerId: String,
    trustedPeerIds: Set<String>
) -> AloneTimeVipValidationResult {
    let current = store.vipPeerIds
    let desired: [String]
    if current.contains(peerId) {
        desired = current.filter { $0 != peerId }
    } else {
        desired = current + [peerId]
    }
    let candidates = desired.map { id in
        AloneTimeVipCandidate(
            peerId: id,
            trust: EtiquetteTrustContext(isTrusted: trustedPeerIds.contains(id))
        )
    }
    return store.configureVipPeers(candidates)
}

/// Warm editorial Floor `-2` card letting people choose up to 2 trusted friends who can still reach
/// them during Alone time.
struct QuietTimeExceptionsCardView: View {
    let store: AloneTimeLocalStore
    let trustedContacts: [MeBotContact]
    let colors: MeThemeResolvedColors

    @State private var feedbackMessage: String?

    var body: some View {
        let trusted = trustedContacts.filter(\.trusted)
        let trustedIds = Set(trusted.map(\.id))

        SpatialEditorialUndergroundCard(colors: colors) {
            Text("Who can reach you")
                .font(.system(size: 20, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            Text("Up to 2 people can still reach you during Alone time.")
                .font(.subheadline)
                .foregroundStyle(colors.secondaryInk)

            if trusted.isEmpty {
                Text("Add a close friend first to let them reach you during Alone time.")
                    .font(.caption)
                    .foregroundStyle(colors.secondaryInk.opacity(0.85))
            } else {
                QuietTimeChipFlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                    ForEach(trusted, id: \.id) { contact in
                        let isSelected = store.vipPeerIds.contains(contact.id)
                        Button {
                            let result = toggleQuietTimeExceptionPeer(
                                store: store,
                                peerId: contact.id,
                                trustedPeerIds: trustedIds
                            )
                            if let rejection = result.rejected.first {
                                feedbackMessage =
                                    rejection.reason == "vip_cap_exceeded"
                                    ? String(localized: "You can choose up to 2 people.")
                                    : String(localized: "Only close friends can be added here.")
                                VipiHaptics.validationFailed()
                            } else {
                                feedbackMessage = nil
                                VipiHaptics.selectionChanged()
                            }
                        } label: {
                            Text(verbatim: contact.displayName)
                                .font(.subheadline.weight(isSelected ? .semibold : .medium))
                                .foregroundStyle(isSelected ? colors.onAction : colors.ink)
                                .lineLimit(1)
                                .padding(.horizontal, 16)
                                .frame(minWidth: 44, minHeight: 44)
                                .background(
                                    isSelected ? colors.actionFill : colors.botCardFill,
                                    in: Capsule()
                                )
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityAddTraits(isSelected ? .isSelected : [])
                        .accessibilityIdentifier("routine-quiet-exception-\(contact.id)")
                    }
                }
            }

            if let feedbackMessage {
                Text(verbatim: feedbackMessage)
                    .font(.caption)
                    .foregroundStyle(colors.secondaryInk)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("routine-quiet-exceptions-card")
    }
}

private struct QuietTimeChipFlowLayout: Layout {
    var horizontalSpacing: CGFloat = 8
    var verticalSpacing: CGFloat = 8

    func sizeThatFits(
        proposal: ProposedViewSize,
        subviews: Subviews,
        cache: inout ()
    ) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var rowWidth: CGFloat = 0
        var rowHeight: CGFloat = 0
        var totalHeight: CGFloat = 0
        var widestRow: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if rowWidth > 0 && rowWidth + horizontalSpacing + size.width > maxWidth {
                totalHeight += rowHeight + verticalSpacing
                widestRow = max(widestRow, rowWidth)
                rowWidth = size.width
                rowHeight = size.height
            } else {
                rowWidth = rowWidth == 0 ? size.width : rowWidth + horizontalSpacing + size.width
                rowHeight = max(rowHeight, size.height)
            }
        }
        totalHeight += rowHeight
        widestRow = max(widestRow, rowWidth)
        return CGSize(width: maxWidth.isFinite ? maxWidth : widestRow, height: totalHeight)
    }

    func placeSubviews(
        in bounds: CGRect,
        proposal: ProposedViewSize,
        subviews: Subviews,
        cache: inout ()
    ) {
        var cursorX = bounds.minX
        var cursorY = bounds.minY
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if cursorX > bounds.minX && cursorX + size.width > bounds.maxX {
                cursorX = bounds.minX
                cursorY += rowHeight + verticalSpacing
                rowHeight = 0
            }
            subview.place(
                at: CGPoint(x: cursorX, y: cursorY),
                proposal: ProposedViewSize(size)
            )
            cursorX += size.width + horizontalSpacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}
