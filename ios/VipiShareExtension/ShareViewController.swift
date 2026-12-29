import Foundation
import Intents
import ObjectiveC
import SwiftUI
import UIKit
import VipiCore

/// Tracks uncommitted staged share directories inside `VipiShareExtension` so tapping `"Cancel"`,
/// staging rejection, interactive swipe-dismissal, or controller teardown immediately deletes
/// `inbox/<shareID>/` and never leaves uncommitted plaintext bytes behind.
@MainActor private final class UncommittedShareTracker {
    private var stagedShareID: String?
    private var isCommitted = false

    func recordStaged(id: String) {
        if let prior = stagedShareID, prior != id, !isCommitted {
            ShareExtensionStager.deleteStagedShare(id: prior)
        }
        stagedShareID = id
        isCommitted = false
    }

    func markCommitted(id: String) {
        if stagedShareID == id {
            isCommitted = true
        }
    }

    func cleanupIfUncommitted() {
        guard !isCommitted, let id = stagedShareID else { return }
        stagedShareID = nil
        ShareExtensionStager.deleteStagedShare(id: id)
    }
}

/// Ownership: Zero-vault-key Share Extension (`com.apple.share-services`).
/// Threading: Streams shared payloads strictly off `@MainActor` in 64 KiB chunks into
/// `group.co.fallsoft.vipi.share/inbox/<share-id>/` with `0o600` + `FileProtectionType.complete`
/// + `isExcludedFromBackup` so 4K videos never blow Apple's ~120 MB extension Jetsam limit.
/// Security: Never holds Signal keys, `MessageVault`, or Keychain access groups; deletes
/// uncommitted staging directories immediately on cancel, rejection, or dismissal.
@MainActor final class ShareViewController: UIViewController {
    private var hostingController: UIHostingController<ShareExtensionRootView>?
    private let tracker = UncommittedShareTracker()

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .clear
        let preselectedTargetID: String? = {
            guard let intent = extensionContext?.intent as? INSendMessageIntent else { return nil }
            let raw = intent.conversationIdentifier?.trimmingCharacters(in: .whitespacesAndNewlines)
            return (raw?.isEmpty == false) ? raw : nil
        }()
        let rootView = ShareExtensionRootView(
            preselectedTargetID: preselectedTargetID,
            tracker: tracker,
            itemsProvider: { [weak self] in
                guard let self else { return [] }
                return (self.extensionContext?.inputItems as? [NSExtensionItem]) ?? []
            },
            onCancel: { [weak self] in
                self?.tracker.cleanupIfUncommitted()
                self?.extensionContext?.cancelRequest(
                    withError: NSError(domain: "co.fallsoft.vipi.share", code: NSUserCancelledError)
                )
            },
            onComplete: { [weak self] shareID, shouldOpenHost in
                guard let self else { return }
                guard shouldOpenHost,
                    let url = URL(string: "\(ShareTargetPolicy.shareURLScheme)://share/\(shareID)")
                else {
                    self.extensionContext?.completeRequest(returningItems: nil)
                    return
                }
                self.attemptOpenHostApp(url: url) { _ in
                    Task { @MainActor in
                        self.extensionContext?.completeRequest(returningItems: nil)
                    }
                }
            }
        )
        let host = UIHostingController(rootView: rootView)
        addChild(host)
        host.view.translatesAutoresizingMaskIntoConstraints = false
        host.view.backgroundColor = .clear
        view.addSubview(host.view)
        NSLayoutConstraint.activate([
            host.view.topAnchor.constraint(equalTo: view.topAnchor),
            host.view.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            host.view.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            host.view.trailingAnchor.constraint(equalTo: view.trailingAnchor)
        ])
        host.didMove(toParent: self)
        hostingController = host
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        tracker.cleanupIfUncommitted()
    }

    private func attemptOpenHostApp(url: URL, completion: @escaping @Sendable (Bool) -> Void) {
        let selector = NSSelectorFromString("openURL:options:completionHandler:")
        let applicationClass: AnyClass? = NSClassFromString("UIApplication")
        var responder: UIResponder? = self
        while let current = responder {
            // On iOS 18+/27+, UIScene precedes UIApplication in the responder chain and responds to
            // `openURL:options:completionHandler:` with a `UISceneOpenExternalURLOptions` parameter
            // rather than `NSDictionary`. Never invoke that selector via unsafeBitCast on UIScene.
            if let applicationClass,
                !(current is UIScene),
                current.isKind(of: applicationClass),
                current.responds(to: selector),
                let imp = class_getMethodImplementation(type(of: current), selector)
            {
                typealias OpenFunc =
                    @convention(c) (
                        AnyObject,
                        Selector,
                        NSURL,
                        NSDictionary,
                        @escaping @convention(block) (Bool) -> Void
                    ) -> Void
                let fn = unsafeBitCast(imp, to: OpenFunc.self)
                fn(current, selector, url as NSURL, [:]) { opened in
                    completion(opened)
                }
                return
            }
            responder = current.next
        }
        if let scene = view.window?.windowScene {
            scene.open(url, options: nil) { opened in
                completion(opened)
            }
            return
        }
        if let context = extensionContext {
            context.open(url) { opened in
                completion(opened)
            }
            return
        }
        completion(false)
    }
}

private struct ShareExtensionRootView: View {
    let preselectedTargetID: String?
    let tracker: UncommittedShareTracker
    let itemsProvider: @MainActor () -> [NSExtensionItem]
    let onCancel: @MainActor () -> Void
    let onComplete: @MainActor (String, Bool) -> Void

    @State private var snapshot = ShareExtensionStager.loadSnapshot()
    @State private var manifest: StagedShareManifest?
    @State private var rejectedReason: String?
    @State private var failed = false
    @State private var queuedNotice = false
    @State private var etiquette: ShareEtiquetteMode = .sendNow
    @State private var selectedDestination: ShareRouteDestination?

    private var resolvedPreselectedTargetID: String? {
        guard let raw = preselectedTargetID?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        if raw.caseInsensitiveCompare("me") == .orderedSame { return "me" }
        return snapshot.targets.first(where: { $0.id.caseInsensitiveCompare(raw) == .orderedSame })?.id
    }

    private var routing: ShareRoutingResult {
        ShareTargetCore.routeShare(
            items: manifest?.items.map(\.descriptor) ?? [],
            isGuest: snapshot.isGuest,
            isSignedIn: snapshot.isSignedIn
        )
    }

    private var effectiveRejection: String? {
        rejectedReason ?? (manifest != nil ? routing.rejectedReason : nil)
    }

    var body: some View {
        VStack {
            Spacer()
            VStack(alignment: .leading, spacing: 12) {
                headerRow
                contentSection
            }
            .padding(20)
            .background(Color(.systemBackground), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .padding(.horizontal, 12)
            .padding(.bottom, 12)
        }
        .task {
            let latestSnapshot = ShareExtensionStager.loadSnapshot()
            snapshot = latestSnapshot
            let inputItems = itemsProvider()
            do {
                let outcome = try await ShareExtensionStager.stage(
                    items: inputItems,
                    snapshot: latestSnapshot,
                    preselectedTargetID: resolvedPreselectedTargetID
                )
                switch outcome {
                case .staged(let staged):
                    tracker.recordStaged(id: staged.id)
                    manifest = staged
                case .rejected(let reason):
                    rejectedReason = reason
                }
            } catch {
                failed = true
            }
        }
    }

    private var headerRow: some View {
        HStack {
            Text("Share to Vipi").font(.headline)
            Spacer()
            Button("Cancel", action: onCancel)
        }
    }

    @ViewBuilder private var contentSection: some View {
        if queuedNotice {
            Text("Queued — open Vipi to send encrypted")
                .font(.subheadline)
        } else if failed {
            Text("Couldn’t read the shared item. Try again.")
                .font(.subheadline)
        } else if let reason = effectiveRejection {
            rejectionView(for: reason)
        } else if manifest == nil {
            ProgressView("Preparing…")
        } else if let current = manifest, !current.items.isEmpty {
            if routing.availableDestinations.count > 1 {
                destinationChips
            }
            etiquettePicker
            targetButtons(for: current)
        } else {
            Text("This file type can’t be shared to Vipi.")
                .font(.subheadline)
        }
    }

    @ViewBuilder private func rejectionView(for reason: String) -> some View {
        switch reason {
        case "signed_out":
            Text("Sign in to Vipi to share items.")
                .font(.subheadline)
        case "guest_media_not_allowed":
            Text("Save your account to share files or media.")
                .font(.subheadline)
        case "file_too_large":
            Text("Files must be 32 MB or smaller.")
                .font(.subheadline)
        default:
            Text("This file type can’t be shared to Vipi.")
                .font(.subheadline)
        }
    }

    private var destinationChips: some View {
        let active = selectedDestination ?? routing.primaryDestination
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(routing.availableDestinations, id: \.self) { dest in
                    Button(Self.destinationTitle(dest)) {
                        selectedDestination = dest
                    }
                    .buttonStyle(.bordered)
                    .tint(active == dest ? .accentColor : .secondary)
                }
            }
        }
    }

    private var etiquettePicker: some View {
        Picker("Delivery", selection: $etiquette) {
            Text("Send now").tag(ShareEtiquetteMode.sendNow)
            Text("Quietly").tag(ShareEtiquetteMode.sendQuietly)
            Text("Next open").tag(ShareEtiquetteMode.nextOpenWindow)
        }
        .pickerStyle(.segmented)
    }

    private func targetButtons(for current: StagedShareManifest) -> some View {
        let me =
            snapshot.targets.first(where: { $0.isMe })
            ?? ShareTargetEntry(
                id: "me", displayName: String(localized: "Me"), handle: nil, isGroup: false, isMe: true)
        let base = [me] + snapshot.targets.filter { !$0.isMe }
        let highlightedID = resolvedPreselectedTargetID
        let choices: [ShareTargetEntry]
        if let highlightedID, let idx = base.firstIndex(where: { $0.id == highlightedID }) {
            var reordered = base
            let selected = reordered.remove(at: idx)
            reordered.insert(selected, at: 0)
            choices = reordered
        } else {
            choices = base
        }
        return ScrollView {
            VStack(spacing: 8) {
                ForEach(choices) { target in
                    let isPreselected = target.id == highlightedID
                    Button {
                        dispatch(current, target: target)
                    } label: {
                        HStack {
                            Text(target.displayName)
                            if let handle = target.handle {
                                Text("@\(handle)")
                                    .font(.footnote)
                                    .opacity(0.8)
                            }
                            Spacer()
                            if isPreselected {
                                Image(systemName: "checkmark.circle.fill")
                                    .accessibilityLabel("Selected")
                            }
                        }
                        .padding(.vertical, 8)
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
        }
        .frame(maxHeight: 220)
    }

    private func resolvedDestination(for target: ShareTargetEntry) -> ShareRouteDestination? {
        if let selectedDestination { return selectedDestination }
        if !target.isMe {
            if routing.availableDestinations.contains(.chatMedia) { return .chatMedia }
            if routing.availableDestinations.contains(.voiceMessage) { return .voiceMessage }
        }
        return routing.primaryDestination
    }

    private func dispatch(_ current: StagedShareManifest, target: ShareTargetEntry) {
        do {
            _ = try ShareExtensionStager.commitShare(
                current,
                targetID: target.id,
                etiquette: etiquette,
                destination: resolvedDestination(for: target)
            )
            tracker.markCommitted(id: current.id)
            queuedNotice = true
            onComplete(current.id, true)
        } catch {
            tracker.cleanupIfUncommitted()
            failed = true
        }
    }

    private static func destinationTitle(_ destination: ShareRouteDestination) -> LocalizedStringKey {
        switch destination {
        case .immersionBrowser: "Open in Browser"
        case .translateGrammar: "Translate / Grammar"
        case .ocrPhoto: "Read Text (OCR)"
        case .chatMedia: "Send media"
        case .voiceMessage: "Send voice note"
        case .customSoundCandidate: "Use as sound"
        case .wayfind: "Wayfind"
        case .encryptedFile: "Send encrypted file"
        case .importHistory: "Import backup"
        case .importAvatarPack: "Import avatar pack"
        }
    }
}
