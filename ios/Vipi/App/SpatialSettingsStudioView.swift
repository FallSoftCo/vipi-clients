import SwiftUI
import VipiCore

/// Visual, zero-Form tactile building blocks for the Spatial Settings Studio and Notification Studio.
enum SpatialSettingsStudioMetrics: Sendable {
    static let tileCornerRadius: CGFloat = 20
    static let heroCornerRadius: CGFloat = 24
    static let gridSpacing: CGFloat = 12
}

/// High-contrast dark plum ink hero card launching the full-screen routine & quiet-hours wizard.
struct SpatialSetYourRoutineHeroCard: View {
    let wakeMinute: Int
    let sleepMinute: Int
    let placeLabel: String
    let action: () -> Void

    var body: some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            ZStack(alignment: .bottomLeading) {
                Canvas { context, size in
                    let grad = Gradient(stops: [
                        .init(color: MeSpaceColorMath.color(fromHex: 0x241122), location: 0.0),
                        .init(color: MeSpaceColorMath.color(fromHex: 0x3D1E37), location: 0.56),
                        .init(color: MeSpaceColorMath.color(fromHex: 0x5B2E46), location: 1.0)
                    ])
                    context.fill(
                        Path(CGRect(origin: .zero, size: size)),
                        with: .linearGradient(grad, startPoint: .zero, endPoint: CGPoint(x: size.width, y: size.height))
                    )
                    // Golden Sun orb
                    let sunCenter = CGPoint(x: size.width * 0.80, y: size.height * 0.34)
                    context.fill(
                        Path(ellipseIn: CGRect(x: sunCenter.x - 44, y: sunCenter.y - 44, width: 88, height: 88)),
                        with: .radialGradient(
                            Gradient(colors: [Color(red: 1.0, green: 0.87, blue: 0.52).opacity(0.55), .clear]),
                            center: sunCenter, startRadius: 6, endRadius: 44
                        )
                    )
                    context.fill(
                        Path(ellipseIn: CGRect(x: sunCenter.x - 16, y: sunCenter.y - 16, width: 32, height: 32)),
                        with: .color(Color(red: 1.0, green: 0.90, blue: 0.60))
                    )
                    // Soft Moon crescent
                    let moonCenter = CGPoint(x: size.width * 0.91, y: size.height * 0.24)
                    context.fill(
                        Path(ellipseIn: CGRect(x: moonCenter.x - 10, y: moonCenter.y - 10, width: 20, height: 20)),
                        with: .color(Color(red: 0.99, green: 0.95, blue: 0.84).opacity(0.95))
                    )
                    context.fill(
                        Path(ellipseIn: CGRect(x: moonCenter.x - 6, y: moonCenter.y - 14, width: 18, height: 18)),
                        with: .color(MeSpaceColorMath.color(fromHex: 0x3D1E37))
                    )
                    // Soft dusk hill ridge
                    var ridge = Path()
                    ridge.move(to: CGPoint(x: 0, y: size.height))
                    ridge.addLine(to: CGPoint(x: 0, y: size.height * 0.78))
                    ridge.addQuadCurve(
                        to: CGPoint(x: size.width, y: size.height * 0.72),
                        control: CGPoint(x: size.width * 0.55, y: size.height * 0.58)
                    )
                    ridge.addLine(to: CGPoint(x: size.width, y: size.height))
                    ridge.closeSubpath()
                    context.fill(ridge, with: .color(Color.black.opacity(0.24)))
                }
                .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 6) {
                    Text(
                        verbatim:
                            "\(CharacterEtiquetteWizardPolicy.formatClock(wakeMinute)) – \(CharacterEtiquetteWizardPolicy.formatClock(sleepMinute))"
                    )
                    .font(.caption2.monospacedDigit().weight(.bold))
                    .foregroundStyle(Color(red: 1.0, green: 0.94, blue: 0.84))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(Color.white.opacity(0.14), in: Capsule())

                    Text("Set your routine")
                        .font(.system(size: 26, weight: .bold, design: .serif))
                        .foregroundStyle(Color.white)

                    HStack(spacing: 6) {
                        Text("Shape your wake & sleep hours, quiet holds, and \(placeLabel) sky")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(Color.white.opacity(0.92))
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                        Spacer(minLength: 4)
                        Image(systemName: "arrow.right.circle.fill")
                            .font(.title3)
                            .foregroundStyle(Color.white)
                            .flipsForRightToLeftLayoutDirection(true)
                            .accessibilityHidden(true)
                    }
                }
                .padding(18)
            }
            .frame(maxWidth: .infinity, minHeight: 146)
            .clipShape(
                RoundedRectangle(cornerRadius: SpatialSettingsStudioMetrics.heroCornerRadius, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: SpatialSettingsStudioMetrics.heroCornerRadius, style: .continuous)
                    .strokeBorder(Color.white.opacity(0.18), lineWidth: 1)
            )
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityIdentifier("settings-set-routine-hero")
    }
}

/// Alias retained for callers referencing the studio hero card by its previous type name.
typealias SpatialTuneVipiHeroCard = SpatialSetYourRoutineHeroCard

/// Reusable ceramic Bento card used across the 2-column Spatial Settings Studio grid.
struct SpatialBentoTile<Preview: View>: View {
    let title: String
    let subtitle: String
    var badgeText: String? = nil
    var tint: Color = VipiPalette.color(.action)
    @ViewBuilder var preview: () -> Preview

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top) {
                preview()
                Spacer(minLength: 4)
                if let badgeText {
                    Text(verbatim: badgeText)
                        .font(.caption2.monospacedDigit().weight(.bold))
                        .foregroundStyle(tint)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(tint.opacity(0.12), in: Capsule())
                        .lineLimit(1)
                }
            }
            Spacer(minLength: 0)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: title)
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(VipiPalette.color(.ink))
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                Text(verbatim: subtitle)
                    .font(.caption2)
                    .foregroundStyle(VipiPalette.color(.secondary))
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, minHeight: 132, alignment: .topLeading)
        .background(
            VipiPalette.color(.surface),
            in: RoundedRectangle(cornerRadius: SpatialSettingsStudioMetrics.tileCornerRadius, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: SpatialSettingsStudioMetrics.tileCornerRadius, style: .continuous)
                .strokeBorder(VipiPalette.color(.separator), lineWidth: 1)
        )
    }
}

/// Live miniature chat-bubble preview toggling Immersion **Deep** vs **Shallow** in 1 tap.
struct ImmersionLensBentoTile: View {
    let mode: ImmersionMode
    let onToggle: () -> Void
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let isDeep = mode == .fullMessages
        Button {
            VipiHaptics.selectionChanged()
            withAnimation(reduceMotion ? nil : .spring(response: 0.30, dampingFraction: 0.78)) {
                onToggle()
            }
        } label: {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Image(systemName: mode.symbolName)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(VipiPalette.color(.action))
                        .accessibilityHidden(true)
                    Spacer()
                    Text(verbatim: mode.title)
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(isDeep ? VipiPalette.color(.onAction) : VipiPalette.color(.action))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(
                            isDeep ? VipiPalette.color(.action) : VipiPalette.color(.action).opacity(0.14),
                            in: Capsule()
                        )
                }

                // Miniature live chat bubble illustrating Deep vs Shallow
                VStack(alignment: .leading, spacing: 4) {
                    Text(verbatim: isDeep ? "¡Hola! ¿Cómo estás?" : "Hey! ¿Cómo estás?")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                        .lineLimit(1)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 5)
                        .background(VipiPalette.color(.incoming), in: RoundedRectangle(cornerRadius: 10))
                    Text(verbatim: isDeep ? "Full immersion" : "Gentle blend")
                        .font(.caption2)
                        .foregroundStyle(VipiPalette.color(.secondary))
                }

                Spacer(minLength: 0)
                VStack(alignment: .leading, spacing: 1) {
                    Text("Immersion Lens")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(VipiPalette.color(.ink))
                    Text("Tap to switch")
                        .font(.caption2)
                        .foregroundStyle(VipiPalette.color(.secondary))
                }
            }
            .padding(14)
            .frame(maxWidth: .infinity, minHeight: 132, alignment: .topLeading)
            .background(
                VipiPalette.color(.surface),
                in: RoundedRectangle(cornerRadius: SpatialSettingsStudioMetrics.tileCornerRadius, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: SpatialSettingsStudioMetrics.tileCornerRadius, style: .continuous)
                    .strokeBorder(
                        isDeep ? VipiPalette.color(.action).opacity(0.45) : VipiPalette.color(.separator),
                        lineWidth: 1
                    )
            )
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(Text("Immersion"))
        .accessibilityValue(Text(verbatim: mode.title))
        .accessibilityIdentifier("settings-immersion-picker")
    }
}

/// Live mini watercolor Horizon swatch shown on the Place, Building & Sky Bento tile.
struct MiniHorizonPlaceSwatch: View {
    let palette: HorizonWatercolorPalette

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(
                    LinearGradient(
                        colors: [palette.skyTop, palette.skyMid, palette.skyHorizon],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(Color.black.opacity(0.20))
            Image(systemName: "building.2.crop.circle.fill")
                .font(.body.weight(.semibold))
                .foregroundStyle(Color.white)
        }
        .frame(width: 46, height: 34)
        .accessibilityHidden(true)
    }
}

/// Vector sound-wave motif used on the Soundscapes Bento tile.
struct SoundWaveMotifBadge: View {
    var body: some View {
        HStack(spacing: 3) {
            ForEach([10.0, 22.0, 14.0, 26.0, 12.0], id: \.self) { h in
                Capsule()
                    .fill(VipiPalette.color(.action))
                    .frame(width: 3.5, height: h)
            }
        }
        .frame(height: 30)
        .accessibilityHidden(true)
    }
}

/// Clean icon badge inside a soft tinted pill circle.
struct StudioTileIconBadge: View {
    let systemImage: String
    var tint: Color = VipiPalette.color(.action)

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 11, style: .continuous)
                .fill(tint.opacity(0.14))
                .frame(width: 38, height: 38)
            Image(systemName: systemImage)
                .font(.body.weight(.semibold))
                .foregroundStyle(tint)
        }
        .accessibilityHidden(true)
    }
}

/// Clean card container used for Settings grouped controls (Appearance, Privacy, Account Vault).
struct SpatialStudioCard<Content: View>: View {
    var strokeColor: Color = VipiPalette.color(.separator)
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            content()
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            VipiPalette.color(.surface),
            in: RoundedRectangle(cornerRadius: SpatialSettingsStudioMetrics.tileCornerRadius, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: SpatialSettingsStudioMetrics.tileCornerRadius, style: .continuous)
                .strokeBorder(strokeColor, lineWidth: 1)
        )
    }
}

/// Tactile segmented pill selector for System / Light / Dark appearance.
struct SettingsAppearancePillStrip: View {
    @Binding var appearance: AppAppearance

    var body: some View {
        HStack(spacing: 6) {
            ForEach(AppAppearance.allCases) { option in
                let selected = appearance == option
                Button {
                    VipiHaptics.selectionChanged()
                    appearance = option
                } label: {
                    Text(LocalizedStringKey(option.title))
                        .font(.caption.weight(selected ? .bold : .medium))
                        .foregroundStyle(selected ? VipiPalette.color(.onAction) : VipiPalette.color(.ink))
                        .frame(maxWidth: .infinity, minHeight: 38)
                        .background(
                            selected ? VipiPalette.color(.action) : VipiPalette.color(.canvas),
                            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                        )
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("settings-appearance-\(option.rawValue)")
            }
        }
    }
}

struct SpatialUnlimitedImmersionCard: View {
    let coordinator: ImmersionQuotaCoordinator
    @Environment(\.openURL) private var openURL
    @State private var statusMessage: String?

    var body: some View {
        SpatialStudioCard {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Unlimited immersion")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(VipiDesign.ink)
                    if coordinator.hasUnlimitedImmersion {
                        Text("Active")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.highlight)
                    } else if let price = coordinator.prefetchedProduct?.displayPrice {
                        Text("\(price)/year")
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                    } else {
                        Text("See unlimited")
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                }
                Spacer()
                if coordinator.hasUnlimitedImmersion {
                    Button("Manage subscriptions") {
                        if let url = URL(string: "https://apps.apple.com/account/subscriptions") {
                            openURL(url)
                        }
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .accessibilityIdentifier("settings-manage-subscriptions")
                } else {
                    Button("Upgrade") {
                        coordinator.openCheckout(fromPauseWave: false, hostTarget: .root)
                    }
                    .font(.caption.weight(.bold))
                    .foregroundStyle(VipiDesign.onHighlight)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(VipiDesign.highlight, in: Capsule())
                    .accessibilityIdentifier("settings-immersion-unlimited-button")
                }
            }
            .accessibilityIdentifier(
                coordinator.hasUnlimitedImmersion ? "settings-immersion-unlimited-active" : "settings-immersion-card"
            )
            Button("Restore purchases") {
                statusMessage = nil
                Task {
                    let restored = await coordinator.restorePurchases()
                    if !restored { statusMessage = coordinator.checkoutError }
                }
            }
            .font(.caption.weight(.medium))
            .foregroundStyle(VipiDesign.secondary)
            if let statusMessage {
                Text(statusMessage)
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
    }
}

struct SpatialAboutVipiCard: View {
    var body: some View {
        SpatialStudioCard {
            Text("About Vipi")
                .font(.caption.weight(.bold))
                .foregroundStyle(VipiDesign.secondary)
            HStack(spacing: 12) {
                Link("Privacy Policy", destination: URL(string: "https://mambovipi.app/privacy.html")!)
                    .font(.caption.weight(.semibold))
                Text("·").foregroundStyle(VipiDesign.secondary)
                Link("Terms of Service", destination: URL(string: "https://mambovipi.app/terms.html")!)
                    .font(.caption.weight(.semibold))
                Text("·").foregroundStyle(VipiDesign.secondary)
                NavigationLink("Licenses and notices") { NoticesView() }
                    .font(.caption.weight(.semibold))
            }
            HStack {
                Text("Made by")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                Spacer()
                Text(verbatim: "FallSoft.Co")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .accessibilityIdentifier("settings-maker-value")
            }
        }
    }
}

struct BlockedPeopleCard: View {
    let chat: ChatSession
    @State private var confirmUnblock: UUID?
    @State private var busyPeer: UUID?
    @State private var notice: String?

    private var sortedPeers: [UUID] {
        chat.blockedPeers.sorted { lhs, rhs in
            let left = displayName(for: lhs)
            let right = displayName(for: rhs)
            let order = left.localizedStandardCompare(right)
            return order == .orderedSame ? lhs.uuidString < rhs.uuidString : order == .orderedAscending
        }
    }

    var body: some View {
        SpatialStudioCard {
            Text("Blocked people")
                .font(.caption.weight(.bold))
                .foregroundStyle(VipiDesign.secondary)
            ForEach(sortedPeers, id: \.self) { peer in
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(displayName(for: peer)).font(.subheadline.weight(.medium))
                        if let username = chat.contacts[peer]?.username {
                            Text(verbatim: "@" + username)
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                    }
                    Spacer(minLength: 8)
                    if busyPeer == peer {
                        ProgressView()
                    } else {
                        Button("Unblock") {
                            notice = nil
                            confirmUnblock = peer
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .disabled(busyPeer != nil || !chat.ready)
                        .accessibilityIdentifier("settings-unblock-" + peer.uuidString.lowercased())
                    }
                }
                .frame(minHeight: 40)
            }
            if let notice {
                Text(notice).font(.caption).foregroundStyle(VipiDesign.destructiveText)
            }
        }
        .alert(
            confirmUnblock.map { peer in
                BlockedPeopleCopy.unblockConfirmationTitle(
                    contactName: chat.contacts[peer]?.display_name,
                    importedName: chat.importedPeers[peer]?.displayName
                )
            } ?? "",
            isPresented: Binding(get: { confirmUnblock != nil }, set: { if !$0 { confirmUnblock = nil } }),
            presenting: confirmUnblock
        ) { peer in
            Button("Cancel", role: .cancel) { confirmUnblock = nil }
            Button("Unblock") { unblock(peer) }
        } message: { _ in
            Text("You can exchange new messages again. Stopped messages won’t be resent.")
        }
    }

    private func displayName(for peer: UUID) -> String {
        BlockedPeopleCopy.rowTitle(
            contactName: chat.contacts[peer]?.display_name,
            importedName: chat.importedPeers[peer]?.displayName
        )
    }

    private func unblock(_ peer: UUID) {
        guard busyPeer == nil else { return }
        confirmUnblock = nil
        busyPeer = peer
        notice = nil
        Task {
            defer { busyPeer = nil }
            do {
                try await chat.setBlocked(false, peer: peer)
            } catch is CancellationError {
                return
            } catch {
                notice = String(localized: "Couldn’t confirm the change. Check your connection and try again.")
            }
        }
    }
}
