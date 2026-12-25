import StoreKit
import SwiftUI
import UIKit
import VipiCore

/// Compact `<30s` native one-sheet checkout for `vipi.immersion.annual`.
/// Displays storefront-authoritative `Product.displayPrice` prominently (`>=` any subordinate
/// monthly equivalent), includes zero `X/100` meter and zero free-trial claims, and provides
/// accessible Restore, Terms, Privacy, and Not now controls.
struct ImmersionCheckoutSheet: View {
    let coordinator: ImmersionQuotaCoordinator
    let visiblePausedItemIds: () -> [String]

    @Environment(\.openURL) private var openURL
    @Environment(\.dismiss) private var dismiss
    @State private var selectedDetent: PresentationDetent = .large

    private static let termsURL = URL(string: "https://mambovipi.app/terms.html")!
    private static let privacyURL = URL(string: "https://mambovipi.app/privacy.html")!

    private var product: StoreKitProductSnapshot? { coordinator.prefetchedProduct }
    private var busy: Bool { coordinator.isPurchasing || coordinator.isRestoring }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                headerSection
                pricingCard
                if let error = coordinator.checkoutError {
                    Text(error)
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.destructiveText)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("immersion-checkout-error")
                }
                primaryActionButton
                renewalDisclosure
                complianceFooter
            }
            .padding(.horizontal, 22)
            .padding(.top, 24)
            .padding(.bottom, 20)
            .frame(maxWidth: 520)
            .frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(VipiDesign.canvas)
        .presentationDetents([.medium, .large], selection: $selectedDetent)
        .presentationDragIndicator(.visible)
        .task {
            if coordinator.prefetchedProduct == nil {
                await coordinator.prefetchAnnualProduct()
            }
        }
        .onDisappear {
            if coordinator.checkoutPresented {
                coordinator.dismissCheckout()
            }
        }
    }

    private var headerSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                Image(systemName: "sparkles")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .accessibilityHidden(true)
                Text("Unlimited immersion")
                    .font(.title2.weight(.bold))
                    .foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
            }
            Text("Keep chatting free forever. Unlock unlimited daily immersion across chats, photos, and the web.")
                .font(.body)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private var pricingCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let product {
                Text("\(product.displayPrice)/year")
                    .font(.system(size: 20, weight: .bold))
                    .foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("immersion-checkout-annual-price")
                if let monthly = product.monthlyEquivalentDisplayPrice {
                    Text("About \(monthly)/month, billed once annually")
                        .font(.system(size: 13, weight: .regular))
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("immersion-checkout-monthly-equiv")
                }
            } else if coordinator.isPrefetchingProduct {
                HStack(spacing: 10) {
                    ProgressView()
                    Text("Checking App Store price…")
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                }
            } else {
                HStack(spacing: 12) {
                    Text("App Store price is unavailable right now.")
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 4)
                    Button("Try again") {
                        Task { await coordinator.prefetchAnnualProduct() }
                    }
                    .font(.subheadline.weight(.semibold))
                    .frame(minHeight: 44)
                }
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.outline.opacity(0.45), lineWidth: 1)
        )
    }

    private var primaryActionButton: some View {
        Button {
            let visible = visiblePausedItemIds()
            Task {
                let unlocked = await coordinator.purchaseAnnual(visiblePausedItemIds: visible)
                if unlocked {
                    dismiss()
                }
            }
        } label: {
            HStack(spacing: 8) {
                if coordinator.isPurchasing {
                    ProgressView()
                        .tint(VipiDesign.onHighlight)
                }
                if let product {
                    Text("Unlock for \(product.displayPrice)/year")
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                } else {
                    Text("Unlock unlimited immersion")
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .font(.headline)
            .frame(maxWidth: .infinity, minHeight: 48)
        }
        .buttonStyle(VipiProminentButtonStyle(cornerRadius: 14, verticalPadding: 4))
        .disabled(busy || product == nil)
        .accessibilityIdentifier("immersion-checkout-purchase")
    }

    private var renewalDisclosure: some View {
        Text(
            "Billed once annually to your Apple Account. Renews automatically unless canceled at least 24 hours before renewal in App Store subscriptions."
        )
        .font(.caption)
        .foregroundStyle(VipiDesign.secondary)
        .fixedSize(horizontal: false, vertical: true)
    }

    private var complianceFooter: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 14) {
                footerButtons
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 16) {
                    restorePurchasesFooterButton
                    notNowFooterButton
                }
                HStack(spacing: 16) {
                    termsFooterButton
                    privacyFooterButton
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .leading, spacing: 4) {
                footerButtons
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .font(.footnote)
        .foregroundStyle(VipiDesign.secondary)
    }

    @ViewBuilder private var footerButtons: some View {
        restorePurchasesFooterButton
        termsFooterButton
        privacyFooterButton
        notNowFooterButton
    }

    private var restorePurchasesFooterButton: some View {
        Button {
            let visible = visiblePausedItemIds()
            Task {
                let restored = await coordinator.restorePurchases(visiblePausedItemIds: visible)
                if restored {
                    dismiss()
                }
            }
        } label: {
            Text("Restore purchases")
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(busy)
        .accessibilityIdentifier("immersion-checkout-restore")
    }

    private var termsFooterButton: some View {
        Button {
            openURL(Self.termsURL)
        } label: {
            Text("Terms")
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("immersion-checkout-terms")
    }

    private var privacyFooterButton: some View {
        Button {
            openURL(Self.privacyURL)
        } label: {
            Text("Privacy")
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("immersion-checkout-privacy")
    }

    private var notNowFooterButton: some View {
        Button {
            coordinator.dismissCheckout()
            dismiss()
        } label: {
            Text("Not now")
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(busy)
        .accessibilityIdentifier("immersion-checkout-not-now")
    }
}

/// Calm reflective inbox card driven by `ImmersionTrendAdvisor` during idle breaks.
/// Never renders an `X/100` meter or fake urgency.
struct ImmersionTrendPromptCard: View {
    let languageName: String
    let activeDays14d: Int
    let onRespond: (TrendPromptResponse) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("You’ve practiced \(languageName) on \(activeDays14d) of the last 14 days.")
                .font(.headline)
                .foregroundStyle(VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
            Text("Chat stays free forever. Unlock unlimited daily immersion whenever you’re ready.")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 10) {
                    promptButtons
                }
                VStack(alignment: .leading, spacing: 6) {
                    promptButtons
                }
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.outline.opacity(0.45), lineWidth: 1)
        )
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("immersion-trend-prompt-card")
    }

    @ViewBuilder private var promptButtons: some View {
        Button {
            onRespond(.seeUnlimited)
        } label: {
            Text("See unlimited")
                .font(.subheadline.weight(.semibold))
                .padding(.horizontal, 12)
                .frame(minHeight: 44)
        }
        .buttonStyle(VipiProminentButtonStyle(cornerRadius: 10, verticalPadding: 0))
        .accessibilityIdentifier("immersion-trend-see-unlimited")

        Button("Not now") {
            onRespond(.notNow)
        }
        .buttonStyle(.bordered)
        .frame(minHeight: 44)
        .accessibilityIdentifier("immersion-trend-not-now")

        Button("Don’t ask again") {
            onRespond(.dontAskAgain)
        }
        .buttonStyle(.plain)
        .font(.footnote)
        .foregroundStyle(VipiDesign.secondary)
        .frame(minHeight: 44)
        .accessibilityIdentifier("immersion-trend-dont-ask")
    }
}

/// Settings section exposing unlimited immersion status, one-sheet checkout, Restore purchases,
/// and App Store subscription management — with zero `X/100` meter.
struct ImmersionSubscriptionSettingsSection: View {
    let coordinator: ImmersionQuotaCoordinator
    @Environment(\.openURL) private var openURL
    @State private var statusMessage: String?

    private static let manageSubscriptionsURL = URL(string: "https://apps.apple.com/account/subscriptions")!

    var body: some View {
        Section {
            if coordinator.hasUnlimitedImmersion {
                LabeledContent("Unlimited immersion") {
                    Text("Active")
                        .foregroundStyle(VipiDesign.highlight)
                }
                .accessibilityIdentifier("settings-immersion-unlimited-active")
                Button("Manage subscriptions") {
                    Task { await openManageSubscriptions() }
                }
                .accessibilityIdentifier("settings-manage-subscriptions")
            } else {
                Button {
                    coordinator.openCheckout(fromPauseWave: false, hostTarget: .root)
                } label: {
                    LabeledContent("Unlimited immersion") {
                        if let price = coordinator.prefetchedProduct?.displayPrice {
                            Text("\(price)/year")
                                .foregroundStyle(VipiDesign.secondary)
                        } else {
                            Text("See unlimited")
                                .foregroundStyle(VipiDesign.highlight)
                        }
                    }
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("settings-immersion-unlimited-button")
            }
            Button("Restore purchases") {
                statusMessage = nil
                Task {
                    let restored = await coordinator.restorePurchases()
                    if !restored {
                        statusMessage = coordinator.checkoutError
                    }
                }
            }
            .disabled(coordinator.isRestoring)
            .accessibilityIdentifier("settings-restore-purchases")
            if let statusMessage {
                Text(statusMessage)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
            }
        } header: {
            Text("Immersion")
        }
        .task {
            if coordinator.prefetchedProduct == nil {
                await coordinator.prefetchAnnualProduct()
            }
        }
    }

    private func openManageSubscriptions() async {
        if let scene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive })
        {
            do {
                try await AppStore.showManageSubscriptions(in: scene)
                return
            } catch {
                openURL(Self.manageSubscriptionsURL)
                return
            }
        }
        openURL(Self.manageSubscriptionsURL)
    }
}

/// Host modifier that presents `ImmersionCheckoutSheet` strictly on the matching presentation
/// surface (`.root`, `.browser`, or `.photoViewer`) so full-screen covers never conflict.
struct ImmersionQuotaSheetModifier: ViewModifier {
    let coordinator: ImmersionQuotaCoordinator?
    let hostTarget: ImmersionQuotaCoordinator.CheckoutHostTarget
    let visiblePausedItemIds: () -> [String]

    func body(content: Content) -> some View {
        content.sheet(
            isPresented: Binding(
                get: {
                    guard let coordinator else { return false }
                    return coordinator.checkoutPresented && coordinator.checkoutHostTarget == hostTarget
                },
                set: { presented in
                    if !presented {
                        coordinator?.dismissCheckout()
                    }
                }
            )
        ) {
            if let coordinator {
                ImmersionCheckoutSheet(
                    coordinator: coordinator,
                    visiblePausedItemIds: visiblePausedItemIds
                )
            }
        }
    }
}
