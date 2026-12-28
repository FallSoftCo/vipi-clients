import StoreKit
import SwiftUI
import UIKit

@main
struct InvitationClip: App {
    var body: some Scene { WindowGroup { InvitationClipView() } }
}

@MainActor
private final class ClipStoreOverlayController: NSObject, SKOverlayDelegate {
    private static let appStoreFallbackURL = URL(string: "https://apps.apple.com/app/id6832624092")
    private var activeOverlay: SKOverlay?
    private var activeOverlayID: ObjectIdentifier?
    private var fallbackAction: (() -> Void)?

    func present(openURL: OpenURLAction, allowBrowserFallback: Bool) {
        fallbackAction =
            allowBrowserFallback
            ? {
                if let url = Self.appStoreFallbackURL {
                    openURL(url)
                }
            } : nil
        guard
            let scene = UIApplication.shared.connectedScenes
                .compactMap({ $0 as? UIWindowScene })
                .first(where: { $0.activationState == .foregroundActive })
                ?? UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first
        else {
            fallbackAction?()
            fallbackAction = nil
            return
        }
        if let existing = activeOverlay {
            existing.delegate = nil
            SKOverlay.dismiss(in: scene)
            activeOverlay = nil
            activeOverlayID = nil
        }
        let overlay = SKOverlay(configuration: SKOverlay.AppClipConfiguration(position: .bottom))
        overlay.delegate = self
        activeOverlay = overlay
        activeOverlayID = ObjectIdentifier(overlay)
        overlay.present(in: scene)
    }

    nonisolated func storeOverlayDidFailToLoad(_ overlay: SKOverlay, error: any Error) {
        let overlayID = ObjectIdentifier(overlay)
        Task { @MainActor in
            guard self.activeOverlayID == overlayID else { return }
            self.activeOverlay = nil
            self.activeOverlayID = nil
            let fallback = self.fallbackAction
            self.fallbackAction = nil
            fallback?()
        }
    }

    nonisolated func storeOverlayDidFinishDismissal(
        _ overlay: SKOverlay, transitionContext: SKOverlay.TransitionContext
    ) {
        let overlayID = ObjectIdentifier(overlay)
        Task { @MainActor in
            if self.activeOverlayID == overlayID {
                self.activeOverlay = nil
                self.activeOverlayID = nil
            }
            self.fallbackAction = nil
        }
    }
}

struct InvitationClipView: View {
    @Environment(\.openURL) private var openURL
    @State private var token: String?
    @State private var kind: InvitationContinuation.Kind = .friend
    @State private var inviterName: String?
    @State private var saved = false
    @State private var failed = false
    @State private var invalidLink = false
    @State private var storeOverlay = ClipStoreOverlayController()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Image("VipiWordmark").resizable().scaledToFit().frame(width: 88, height: 75)
                    .accessibilityLabel("Vipi")
                Image(
                    systemName: saved
                        ? "checkmark.circle.fill" : (kind == .group ? "person.3.fill" : "person.2.fill")
                )
                .font(.largeTitle).foregroundStyle(.tint).accessibilityHidden(true)
                Text(
                    saved
                        ? "Invitation saved"
                        : (kind == .group
                            ? "Join group on Vipi"
                            : ((token != nil ? inviterName : nil).map { "Chat with \($0) on Vipi" } ?? "Chat on Vipi"))
                )
                .font(.largeTitle.bold())
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
                if saved {
                    Text(
                        kind == .group
                            ? "Install Vipi on this device and sign in to review and join the group."
                            : "Install Vipi on this device and sign in to open your conversation."
                    )
                    .fixedSize(horizontal: false, vertical: true)
                } else if token != nil {
                    Text(
                        kind == .group
                            ? "Save this group invitation, then install Vipi to join the group. You can write in your own language."
                            : "Save this invitation, then install Vipi to chat with your friend. You can write in your own language."
                    )
                    .fixedSize(horizontal: false, vertical: true)
                } else if invalidLink {
                    Text(
                        "This invitation link looks incomplete or uses an older format. Install Vipi to get started or ask your friend for a fresh link."
                    )
                    .fixedSize(horizontal: false, vertical: true)
                } else {
                    Text("Open the invitation link your friend shared.")
                        .fixedSize(horizontal: false, vertical: true)
                }
                if failed {
                    Text("Couldn’t save the invitation. Try again or reopen the original link after installing Vipi.")
                        .foregroundStyle(VipiPalette.color(.failed))
                        .fixedSize(horizontal: false, vertical: true)
                }
                ClipImmersionPreviewCard()
            }
            .frame(maxWidth: 500, alignment: .leading)
            .padding(28)
            .frame(maxWidth: .infinity)
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if let token {
                Button {
                    let wasAlreadySaved = saved
                    if !saved {
                        do {
                            try ClipInvitationHandoff.save(token: token, kind: kind, inviterName: inviterName)
                            saved = true
                            failed = false
                        } catch {
                            failed = true
                            return
                        }
                    }
                    // On initial Save, show inline "Invitation saved" + non-disruptive SKOverlay;
                    // on explicit "Get Vipi" taps, fall back to the App Store URL if SKOverlay fails.
                    storeOverlay.present(openURL: openURL, allowBrowserFallback: wasAlreadySaved)
                } label: {
                    Text(saved ? "Get Vipi" : "Save invitation").font(.headline)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent).foregroundStyle(VipiPalette.color(.onAction))
                .buttonBorderShape(.capsule)
                .frame(maxWidth: 500)
                .padding(.horizontal, 28)
                .padding(.vertical, 14)
                .frame(maxWidth: .infinity)
                .background(VipiPalette.color(.canvas))
            } else {
                Button {
                    storeOverlay.present(openURL: openURL, allowBrowserFallback: true)
                } label: {
                    Text("Get Vipi").font(.headline)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent).foregroundStyle(VipiPalette.color(.onAction))
                .buttonBorderShape(.capsule)
                .frame(maxWidth: 500)
                .padding(.horizontal, 28)
                .padding(.vertical, 14)
                .frame(maxWidth: .infinity)
                .background(VipiPalette.color(.canvas))
                .accessibilityIdentifier("clip-get-vipi-fallback")
            }
        }
        .foregroundStyle(VipiPalette.color(.ink))
        .tint(VipiPalette.color(.action))
        .background(VipiPalette.color(.canvas).ignoresSafeArea())
        .task { hydrateSavedInvitationIfNeeded() }
        .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { receive($0.webpageURL) }
        .onOpenURL { receive($0) }
    }

    private func hydrateSavedInvitationIfNeeded() {
        guard token == nil, !invalidLink else { return }
        guard let existing = try? ClipInvitationHandoff.read() else { return }
        token = existing.token
        kind = existing.kind
        inviterName = existing.inviterName
        saved = true
        failed = false
        invalidLink = false
    }

    private func receive(_ url: URL?) {
        let current = InvitationContinuation.ClipReceiveState(
            token: token,
            kind: kind,
            inviterName: inviterName,
            invalidLink: invalidLink,
            saved: saved,
            failed: failed,
            showStore: false
        )
        let persisted = try? ClipInvitationHandoff.read()
        let next = InvitationContinuation.resolveClipReceive(
            url: url, current: current, persisted: persisted)
        guard next != current else { return }
        token = next.token
        kind = next.kind
        inviterName = next.inviterName
        invalidLink = next.invalidLink
        saved = next.saved
        failed = next.failed
    }
}

private struct ClipImmersionPreviewCard: View {
    private enum Mode: String, CaseIterable {
        case shallow = "Shallow"
        case deep = "Deep"

        var localizedTitle: String {
            switch self {
            case .shallow: return String(localized: "Shallow")
            case .deep: return String(localized: "Deep")
            }
        }
    }

    @State private var mode: Mode = .deep
    @State private var revealing = false
    @State private var revealedDuringPress = false
    @State private var revealTask: Task<Void, Never>?

    private var displayedText: AttributedString {
        if revealing {
            return AttributedString("Wait — did you actually make the last train? I saved you some warm dinner.")
        }
        switch mode {
        case .shallow:
            var word = AttributedString("cena caliente")
            word.backgroundColor = VipiPalette.color(.practiceFill)
            word.foregroundColor = VipiPalette.color(.practiceInk)
            word.font = .title3.weight(.semibold)
            return AttributedString("Wait — did you actually make the last train? I saved you some ") + word
                + AttributedString(".")
        case .deep:
            return AttributedString(
                "Espera, ¿de verdad alcanzaste el último tren? Te guardé cena caliente."
            )
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) {
                    headerTitle
                    Spacer(minLength: 8)
                    modeButtons
                }
                VStack(alignment: .leading, spacing: 8) {
                    headerTitle
                    modeButtons
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                Text(displayedText)
                    .font(.title3)
                    .foregroundStyle(VipiPalette.color(.ink))
                    .fixedSize(horizontal: false, vertical: true)
                Text(revealing ? "Original · English" : (mode == .shallow ? "Shallow · Spanish" : "Deep · Spanish"))
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiPalette.color(.secondary))
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiPalette.color(.incoming), in: RoundedRectangle(cornerRadius: 16))
            .overlay(
                RoundedRectangle(cornerRadius: 16).strokeBorder(VipiPalette.color(.incomingEdge), lineWidth: 1)
            )
            .contentShape(RoundedRectangle(cornerRadius: 16))
            .onTapGesture {
                if revealedDuringPress {
                    revealedDuringPress = false
                    return
                }
                guard !revealing else { return }
                mode = mode == .shallow ? .deep : .shallow
            }
            .onLongPressGesture(
                minimumDuration: 0.25, maximumDistance: 16,
                perform: {},
                onPressingChanged: { pressing in
                    revealTask?.cancel()
                    revealTask = nil
                    if pressing {
                        revealedDuringPress = false
                        revealTask = Task { @MainActor in
                            try? await Task.sleep(for: .milliseconds(180))
                            guard !Task.isCancelled else { return }
                            revealedDuringPress = true
                            revealing = true
                        }
                    } else {
                        revealing = false
                    }
                }
            )
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("clip-immersion-sample")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction(named: "Switch Shallow or Deep") {
                mode = mode == .shallow ? .deep : .shallow
            }
            .accessibilityAction(named: revealing ? "Show practice text" : "Reveal original") {
                revealing.toggle()
            }
            Text("Tap to switch Shallow and Deep · Press and hold to reveal original")
                .font(.footnote)
                .foregroundStyle(VipiPalette.color(.secondary))
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(16)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(VipiPalette.color(.separator), lineWidth: 1))
        .onDisappear {
            revealTask?.cancel()
            revealTask = nil
            revealing = false
        }
    }

    private var headerTitle: some View {
        Text("Try immersion")
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(VipiPalette.color(.secondary))
            .fixedSize(horizontal: false, vertical: true)
    }

    private var modeButtons: some View {
        HStack(spacing: 6) {
            ForEach(Mode.allCases, id: \.self) { option in
                Button {
                    revealing = false
                    mode = option
                } label: {
                    Text(option.localizedTitle)
                        .font(.footnote.weight(.semibold))
                        .padding(.horizontal, 12)
                        .frame(minHeight: 44)
                        .foregroundStyle(
                            mode == option ? VipiPalette.color(.onAction) : VipiPalette.color(.ink)
                        )
                        .background(
                            mode == option ? VipiPalette.color(.action) : VipiPalette.color(.subdued),
                            in: Capsule()
                        )
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(mode == option ? .isSelected : [])
                .accessibilityIdentifier("clip-immersion-" + option.rawValue.lowercased())
            }
        }
    }
}
