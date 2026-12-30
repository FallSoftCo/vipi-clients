import SwiftUI

/// Contact identity already held locally; no photo endpoint or upload is implied.
enum ContactMonogram {
    static func text(_ name: String) -> String {
        let words = name.split(whereSeparator: { $0.isWhitespace })
        guard let first = words.first?.first else { return "?" }
        return String(first) + (words.count > 1 ? words.last!.first.map(String.init) ?? "" : "")
    }
    static func colorIndex(_ peer: UUID) -> Int {
        let bytes = peer.uuid
        return Int((bytes.7 ^ bytes.15) & 3)
    }
}

struct ContactAvatar: View {
    let peer: UUID
    let name: String
    var size: CGFloat = 30
    var jpeg: Data? = nil
    var isGroup = false
    @ScaledMetric(relativeTo: .headline) private var scale: CGFloat = 1
    @State private var decodedImage: UIImage?
    @State private var decodedKey: String?
    private var diameter: CGFloat { min(size * scale, size * 1.45) }
    private var maxPixelSize: Int { max(64, Int((diameter * 3).rounded(.up))) }
    private var tint: Color { VipiPalette.avatar(ContactMonogram.colorIndex(peer)) }
    private var imageKey: String? {
        jpeg.map { DecodedImageCache.avatarKey(peer: peer, data: $0, maxPixelSize: maxPixelSize) }
    }
    var body: some View {
        let currentKey = imageKey
        let photo = currentKey.flatMap { key in
            DecodedImageCache.shared.cachedImage(for: key) ?? (decodedKey == key ? decodedImage : nil)
        }
        Group {
            if let photo {
                Image(uiImage: photo).resizable().scaledToFill()
            } else if isGroup {
                Image(systemName: "person.2.fill")
            } else {
                Text(ContactMonogram.text(name))
            }
        }
        .font(.system(size: diameter * 0.36, weight: .semibold, design: .rounded))
        .foregroundStyle(VipiDesign.ink)
        .frame(width: diameter, height: diameter)
        .clipShape(Circle()).background(tint, in: Circle())
        .overlay(Circle().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
        .accessibilityHidden(true)
        .task(id: currentKey) {
            guard let jpeg, let key = currentKey else {
                decodedKey = nil
                decodedImage = nil
                return
            }
            if let cached = DecodedImageCache.shared.cachedImage(for: key) {
                decodedKey = key
                decodedImage = cached
                return
            }
            let image = await DecodedImageCache.shared.decodeAndCache(
                data: jpeg, key: key, maxPixelSize: maxPixelSize)
            guard !Task.isCancelled else { return }
            decodedKey = key
            decodedImage = image
        }
    }
}

struct MessageDeliveryMark: View {
    let state: String
    static func localizedDescription(_ value: String) -> String {
        switch value {
        case "read": String(localized: "Read")
        case "delivered": String(localized: "Delivered")
        case "accepted": String(localized: "Sent")
        case "expired": String(localized: "Not delivered · 72 hours passed")
        case "failed", "unavailable", "identity_changed": String(localized: "Not delivered")
        case "cancelled": String(localized: "Stopped")
        case "queued", "pending": String(localized: "Waiting to send")
        case "imported": String(localized: "Saved history")
        default: ""
        }
    }
    static func singleSymbol(_ value: String) -> String? {
        switch value {
        case "accepted": "checkmark"
        case "failed", "expired", "unavailable", "identity_changed": "exclamationmark.circle"
        case "cancelled": "minus.circle"
        case "queued", "pending": "clock"
        case "imported": "archivebox"
        default: nil
        }
    }
    @Environment(\.vipiOutgoingMessage) private var outgoing
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @ScaledMetric(relativeTo: .caption) private var doubleCheckWidth: CGFloat = 22
    @ScaledMetric(relativeTo: .caption) private var doubleCheckOffset: CGFloat = 3
    private var doubleCheck: Bool { state == "delivered" || state == "read" }
    private var failed: Bool { ["failed", "expired", "unavailable", "identity_changed"].contains(state) }
    private var primarySymbol: String? { doubleCheck ? "checkmark" : Self.singleSymbol(state) }
    private var markColor: Color {
        if state == "read" { return VipiDesign.messageRead(outgoing) }
        return failed ? VipiDesign.messageFailure(outgoing) : VipiDesign.messageSecondary(outgoing)
    }
    var body: some View {
        ZStack {
            if let symbol = primarySymbol {
                Image(systemName: symbol)
                    .contentTransition(.symbolEffect(.replace.downUp.byLayer))
                    .offset(x: doubleCheck ? -doubleCheckOffset : 0)
                    .animation(reduceMotion ? nil : VipiMotion.snappy, value: state)
            }
            if doubleCheck {
                Image(systemName: "checkmark")
                    .offset(x: doubleCheckOffset)
                    .transition(reduceMotion ? .opacity : .scale(scale: 0.65).combined(with: .opacity))
            }
        }
        .frame(width: doubleCheck ? doubleCheckWidth : nil)
        .frame(minWidth: 14)
        .font(.caption.weight(.semibold))
        .foregroundStyle(markColor)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: state)
        .accessibilityElement(children: .ignore).accessibilityLabel(Self.localizedDescription(state))
        .accessibilityRespondsToUserInteraction(false)
        .accessibilityIdentifier("message-state-" + state)
    }
}

struct ReplyNotificationInvitation: View {
    let previews: Bool
    let denied: Bool
    let busy: Bool
    var prompt: NotificationPromptCoordinator.ConversationPrompt? = nil
    let notify: () -> Void
    let dismiss: () -> Void
    @Environment(\.dynamicTypeSize) private var textSize
    @Environment(\.colorScheme) private var colorScheme

    private var headingText: String? {
        guard let prompt else { return nil }
        if prompt.isGroup {
            return prompt.targetName.isEmpty
                ? String(localized: "Get notified for this group")
                : String(localized: "Get notified for \(prompt.targetName)")
        }
        if prompt.trigger == .receivedMessage {
            return prompt.targetName.isEmpty
                ? String(localized: "Get notified when friends reply")
                : String(localized: "Get notified when \(prompt.targetName) replies")
        }
        return nil
    }

    private var detailText: String {
        if let prompt, prompt.isGroup {
            guard previews else {
                return String(
                    localized: "Turn on notifications so you don’t miss new messages. Message text stays hidden.")
            }
            return prompt.targetName.isEmpty
                ? String(localized: "Turn on notifications so you don’t miss new group messages.")
                : String(localized: "Turn on notifications so you don’t miss new messages in \(prompt.targetName).")
        }
        if let prompt, prompt.trigger == .receivedMessage {
            guard previews else {
                return String(
                    localized: "Turn on notifications so you don’t miss new messages. Message text stays hidden.")
            }
            return prompt.targetName.isEmpty
                ? String(localized: "Turn on notifications so you don’t miss new messages.")
                : String(localized: "Turn on notifications so you don’t miss \(prompt.targetName)’s messages.")
        }
        return previews
            ? String(localized: "See your friend’s reply in a notification.")
            : String(localized: "Get notified when your friend replies. The message stays hidden.")
    }

    private var actionTitle: LocalizedStringKey {
        if denied { return "Open Settings" }
        if let prompt, prompt.isGroup || prompt.trigger == .receivedMessage { return "Turn on" }
        return "Notify me"
    }

    var body: some View {
        let shadowOpacity = colorScheme == .dark ? 0.2 : 0.07
        let actions =
            textSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2)) : AnyLayout(HStackLayout(spacing: 12))
        HStack(alignment: .top, spacing: 12) {
            if !textSize.isAccessibilitySize {
                Image(systemName: "bell.badge.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .frame(width: 34, height: 34)
                    .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                    .padding(.top, 1)
                    .accessibilityHidden(true)
            }
            VStack(alignment: .leading, spacing: 4) {
                if let headingText {
                    Text(headingText)
                        .foregroundStyle(VipiDesign.ink)
                        .font(.subheadline.weight(.semibold))
                        .fixedSize(horizontal: false, vertical: true)
                    Text(detailText)
                        .foregroundStyle(VipiDesign.secondary)
                        .font(.footnote)
                        .fixedSize(horizontal: false, vertical: true)
                } else {
                    Text(detailText)
                        .foregroundStyle(VipiDesign.ink)
                        .font(.subheadline)
                        .fixedSize(horizontal: false, vertical: true)
                }
                actions {
                    Button(action: notify) {
                        Text(actionTitle)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.highlight)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .background(VipiDesign.highlight.opacity(0.14), in: Capsule())
                            .frame(minHeight: 44, alignment: .leading)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(busy)
                    .opacity(busy ? 0.6 : 1)
                    .accessibilityIdentifier("reply-notification-enable")
                    Button(action: dismiss) {
                        Text("Not now")
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(VipiDesign.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.horizontal, 6)
                            .frame(minHeight: 44, alignment: .leading)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("reply-notification-defer")
                }
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 14).padding(.top, 12).padding(.bottom, 6)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
        .overlay(
            RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .shadow(color: VipiLightBubbleDepth.shadowColor.opacity(shadowOpacity), radius: 6, y: 2)
        .padding(.horizontal, 14).padding(.top, 8)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("reply-notification-invitation")
    }
}

/// Intersections use measured screen coordinates after safe-area/IME clipping.
enum ChatMessageVisibility {
    static func viewport(
        frame: CGRect, containerHeight: CGFloat, topInset: CGFloat, bottomInset: CGFloat, composer: CGRect
    ) -> CGRect {
        guard frame.width > 0, containerHeight > 0 else { return .zero }
        // SwiftUI can report the already clipped container frame. Applying
        // ScrollGeometry's content insets again would erase its readable area.
        let clipped = abs(frame.height - containerHeight) < 1
        let top = frame.minY + (clipped ? 0 : topInset)
        let bottom = min(frame.maxY - (clipped ? 0 : bottomInset), composer.height > 0 ? composer.minY : frame.maxY)
        return CGRect(x: frame.minX, y: top, width: frame.width, height: max(0, bottom - top))
    }
    static func containsReadableMessage(_ frame: CGRect, in viewport: CGRect) -> Bool {
        guard frame.height > 0, viewport.height > 0 else { return false }
        let intersection = viewport.intersection(frame)
        return !intersection.isNull && intersection.height >= min(32, frame.height / 2) && intersection.width >= 24
    }
}

/// Shared by the conversation and native color qualification; metadata and
/// UIKit mixed/full text receive the same explicit message context.
struct VipiMessageBubbleShape: InsettableShape {
    let outgoing: Bool
    private var inset: CGFloat = 0

    init(outgoing: Bool) {
        self.outgoing = outgoing
    }

    private var radius: CGFloat { max(0, 18 - inset) }
    private var tail: CGFloat { max(0, 5 - inset) }

    func path(in rect: CGRect) -> Path {
        let bounds = rect.insetBy(dx: inset, dy: inset)
        return UnevenRoundedRectangle(
            cornerRadii: RectangleCornerRadii(
                topLeading: radius,
                bottomLeading: outgoing ? radius : tail,
                bottomTrailing: outgoing ? tail : radius,
                topTrailing: radius
            ), style: .continuous
        ).path(in: bounds)
    }

    func inset(by amount: CGFloat) -> VipiMessageBubbleShape {
        var value = self
        value.inset += amount
        return value
    }
}

struct MessageBubbleSurface: ViewModifier {
    let outgoing: Bool
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.vipiThemeId) private var themeId
    func body(content: Content) -> some View {
        let shape = VipiMessageBubbleShape(outgoing: outgoing)
        let dark = colorScheme == .dark
        let lightShadow = VipiThemePalettes.bubbleShadow(theme: themeId)
        content.environment(\.vipiOutgoingMessage, outgoing)
            .foregroundStyle(VipiPalette.color(outgoing ? .outgoingInk : .ink, theme: themeId))
            .background {
                shape.fill(VipiPalette.color(outgoing ? .outgoing : .incoming, theme: themeId))
                    .shadow(
                        color: dark ? .black.opacity(0.035) : lightShadow.color.opacity(lightShadow.opacity),
                        radius: dark ? 2 : VipiLightBubbleDepth.shadowRadius, x: 0,
                        y: dark ? 1 : VipiLightBubbleDepth.shadowY)
            }
            .overlay(
                shape.strokeBorder(
                    dark
                        ? VipiDesign.bubbleBorder(theme: themeId)
                        : VipiPalette.color(outgoing ? .outgoingEdge : .incomingEdge, theme: themeId),
                    lineWidth: dark ? 0.75 : VipiLightBubbleDepth.strokeWidth))
    }
}

struct BubbleStretchesWidthKey: LayoutValueKey {
    static let defaultValue = false
}

/// Aligns body elements cleanly, stretches full-width cards (like quoted
/// replies) to match the bubble's natural content width without inflating narrow
/// bubbles, and pins the metadata footer to the bottom-trailing corner.
struct BubbleFooterColumnLayout: Layout {
    let outgoing: Bool
    var spacing: CGFloat = 2

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        guard !subviews.isEmpty else { return .zero }
        let widthLimit = proposal.width
        let childProposal = ProposedViewSize(width: widthLimit, height: nil)
        let sizes = subviews.map { $0.sizeThatFits(childProposal) }
        let maxW = sizes.map(\.width).max() ?? 0
        let totalH = sizes.map(\.height).reduce(0, +) + spacing * CGFloat(max(0, subviews.count - 1))
        return CGSize(width: widthLimit.map { min(maxW, $0) } ?? maxW, height: totalH)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        guard !subviews.isEmpty else { return }
        let childProposal = ProposedViewSize(width: bounds.width, height: nil)
        var y = bounds.minY
        for index in subviews.indices {
            let subview = subviews[index]
            let stretch = subview[BubbleStretchesWidthKey.self]
            let activeProposal = stretch ? ProposedViewSize(width: bounds.width, height: nil) : childProposal
            let size = subview.sizeThatFits(activeProposal)
            let isFooter = index == subviews.count - 1
            let x: CGFloat =
                stretch
                ? bounds.minX
                : isFooter
                    ? max(bounds.minX, bounds.maxX - size.width)
                    : bounds.minX
            subview.place(
                at: CGPoint(x: x, y: y), anchor: .topLeading,
                proposal: ProposedViewSize(width: stretch ? bounds.width : size.width, height: size.height))
            y += size.height + spacing
        }
    }
}

/// Measures natural compact width from its content view (child 1) while
/// allowing its background card (child 0) to expand to the full proposed
/// width when placed inside a wider bubble.
struct BubbleQuoteCardLayout: Layout {
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        guard subviews.count >= 2 else { return subviews.first?.sizeThatFits(proposal) ?? .zero }
        let content = subviews[1].sizeThatFits(proposal)
        if let proposed = proposal.width, proposed.isFinite, proposed > content.width {
            return CGSize(width: proposed, height: content.height)
        }
        return content
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        guard subviews.count >= 2 else {
            subviews.first?.place(at: bounds.origin, anchor: .topLeading, proposal: proposal)
            return
        }
        let bgProposal = ProposedViewSize(width: bounds.width, height: bounds.height)
        subviews[0].place(at: bounds.origin, anchor: .topLeading, proposal: bgProposal)
        subviews[1].place(
            at: bounds.origin, anchor: .topLeading,
            proposal: ProposedViewSize(width: bounds.width, height: nil))
    }
}

/// Docks an applied reaction pill along the top-outer bubble shoulder using its measured height
/// so it clears text/quotes inside without shifting vertical row layout.
struct TopOuterReactionOverlay: ViewModifier {
    let outgoing: Bool
    let badge: AnyView?
    var showRestingCornerHint: Bool = false
    var isCornerArming: Bool = false
    var onTapReactionCorner: (() -> Void)? = nil
    var onReactionCueFrame: ((CGRect) -> Void)? = nil
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.layoutDirection) private var layoutDirection
    @State private var badgeHeight: CGFloat = 22

    private var inwardOffsetX: CGFloat {
        (outgoing ? 8 : -8) * (layoutDirection == .rightToLeft ? -1 : 1)
    }

    func body(content: Content) -> some View {
        let showInteractiveResting =
            badge == nil && !isCornerArming && showRestingCornerHint && onTapReactionCorner != nil
        let visualInset = showInteractiveResting ? ReactionCornerMetrics.restingVisualInset : 0
        let cueOffsetY: CGFloat =
            showInteractiveResting
            ? -(ReactionCornerMetrics.restingVisualInset + 2)
            : (isCornerArming ? -3 : -2)
        content
            .overlay(alignment: outgoing ? .topLeading : .topTrailing) {
                ZStack(alignment: outgoing ? .topLeading : .topTrailing) {
                    if let badge {
                        badge
                            .onGeometryChange(for: CGFloat.self) {
                                $0.size.height
                            } action: {
                                if $0 > 0 { badgeHeight = $0 }
                            }
                            .offset(x: inwardOffsetX, y: -max(0, badgeHeight - 4))
                            .transition(
                                reduceMotion
                                    ? .opacity
                                    : .scale(scale: 0.65, anchor: outgoing ? .bottomLeading : .bottomTrailing)
                                        .combined(with: .opacity)
                            )
                    }
                }
                .animation(
                    reduceMotion
                        ? VipiMotion.reducedFade
                        : (badge != nil ? VipiMotion.bouncyMicro : VipiMotion.exitFast),
                    value: badge != nil
                )
            }
            .overlay(alignment: outgoing ? .topLeading : .topTrailing) {
                ZStack {
                    if badge == nil && isCornerArming {
                        ReactionCornerArmingCue(outgoing: outgoing)
                            .offset(y: cueOffsetY)
                            .transition(
                                reduceMotion
                                    ? .opacity
                                    : .scale(scale: 0.72, anchor: outgoing ? .bottomLeading : .bottomTrailing)
                                        .combined(with: .opacity)
                            )
                    } else if badge == nil && showRestingCornerHint {
                        ReactionCornerRestingMark(outgoing: outgoing, onTap: onTapReactionCorner)
                            .onGeometryChange(for: CGRect.self) {
                                $0.frame(in: .global)
                            } action: { frame in
                                if onTapReactionCorner != nil {
                                    onReactionCueFrame?(frame)
                                }
                            }
                            .onDisappear {
                                if onTapReactionCorner != nil {
                                    onReactionCueFrame?(.zero)
                                }
                            }
                            .offset(y: cueOffsetY)
                            .transition(.opacity)
                    }
                }
                .fixedSize()
                // Placed directly on the overlay root so SwiftUI offsets the visible chip 4pt outside the bubble.
                .alignmentGuide(outgoing ? .leading : .trailing) { d in
                    outgoing
                        ? d[.trailing] - visualInset + ReactionCornerMetrics.outwardCornerGap
                        : d[.leading] + visualInset - ReactionCornerMetrics.outwardCornerGap
                }
                .animation(
                    reduceMotion ? VipiMotion.reducedFade : VipiMotion.exitFast,
                    value: badge != nil
                )
                .animation(
                    reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy,
                    value: isCornerArming
                )
                .animation(
                    reduceMotion ? VipiMotion.reducedFade : VipiMotion.exitFast,
                    value: showRestingCornerHint
                )
            }
    }
}

/// One message row shared by conversations and onboarding. Content keeps its
/// natural width, long messages stop at the production gutter, and the bubble
/// surface is always supplied by the same presentation primitive.
struct MessageBubbleRow<Content: View>: View {
    let outgoing: Bool
    var highlighted: Bool = false
    var isActionTarget: Bool = false
    var isPressed: Bool = false
    var isCornerArming: Bool = false
    var showRestingCornerHint: Bool = false
    var onBubbleFrame: ((CGRect) -> Void)? = nil
    var onTapReactionCorner: (() -> Void)? = nil
    var onReactionCueFrame: ((CGRect) -> Void)? = nil
    var topOuterBadge: AnyView? = nil
    var leadingSideAccessory: AnyView? = nil
    let content: Content
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    init(
        outgoing: Bool, highlighted: Bool = false, isActionTarget: Bool = false,
        isPressed: Bool = false, isCornerArming: Bool = false, showRestingCornerHint: Bool = false,
        onBubbleFrame: ((CGRect) -> Void)? = nil,
        onTapReactionCorner: (() -> Void)? = nil,
        onReactionCueFrame: ((CGRect) -> Void)? = nil,
        topOuterBadge: AnyView? = nil,
        leadingSideAccessory: AnyView? = nil,
        @ViewBuilder content: () -> Content
    ) {
        self.outgoing = outgoing
        self.highlighted = highlighted
        self.isActionTarget = isActionTarget
        self.isPressed = isPressed
        self.isCornerArming = isCornerArming
        self.showRestingCornerHint = showRestingCornerHint
        self.onBubbleFrame = onBubbleFrame
        self.onTapReactionCorner = onTapReactionCorner
        self.onReactionCueFrame = onReactionCueFrame
        self.topOuterBadge = topOuterBadge
        self.leadingSideAccessory = leadingSideAccessory
        self.content = content()
    }
    private var rowScale: CGFloat {
        guard !reduceMotion else { return 1.0 }
        if isActionTarget { return 1.02 }
        if isCornerArming { return 1.01 }
        if isPressed { return 0.985 }
        return 1.0
    }
    var body: some View {
        let shape = VipiMessageBubbleShape(outgoing: outgoing)
        HStack(alignment: .center, spacing: 4) {
            if outgoing { Spacer(minLength: 38) }
            if outgoing, let leadingSideAccessory {
                leadingSideAccessory
                    .padding(.top, 12)
            }
            content
                .modifier(MessageBubbleSurface(outgoing: outgoing))
                .overlay {
                    ZStack {
                        shape.fill(
                            VipiDesign.focus.opacity(
                                highlighted ? 0.12 : (isPressed ? (outgoing ? 0.08 : 0.06) : 0)
                            )
                        )
                        shape.strokeBorder(VipiDesign.focus.opacity(highlighted ? 0.42 : 0), lineWidth: 1.5)
                        ReactionCornerBubbleGlow(shape: shape, outgoing: outgoing, isArming: isCornerArming)
                    }
                    .allowsHitTesting(false)
                    .animation(reduceMotion ? nil : .easeInOut(duration: 0.25), value: highlighted)
                    .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isPressed)
                }
                .onGeometryChange(for: CGRect.self) {
                    $0.frame(in: .global)
                } action: {
                    onBubbleFrame?($0)
                }
                .modifier(
                    TopOuterReactionOverlay(
                        outgoing: outgoing,
                        badge: topOuterBadge,
                        showRestingCornerHint: showRestingCornerHint && !isActionTarget,
                        isCornerArming: isCornerArming && !isActionTarget,
                        onTapReactionCorner: onTapReactionCorner,
                        onReactionCueFrame: onReactionCueFrame
                    )
                )
                .scaleEffect(rowScale, anchor: isCornerArming ? (outgoing ? .topLeading : .topTrailing) : .center)
                .shadow(
                    color: isActionTarget
                        ? .black.opacity(colorScheme == .dark ? 0.36 : 0.18)
                        : (isCornerArming ? VipiDesign.highlight.opacity(0.14) : .clear),
                    radius: isActionTarget ? 14 : (isCornerArming ? 6 : 0),
                    y: isActionTarget ? 4 : (isCornerArming ? 2 : 0)
                )
                .animation(
                    reduceMotion ? nil : (isActionTarget ? VipiMotion.snappy : VipiMotion.exitFast),
                    value: isActionTarget
                )
                .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isPressed)
                .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isCornerArming)
                .padding(.top, 12)
            if !outgoing { Spacer(minLength: 38) }
        }
    }
}
