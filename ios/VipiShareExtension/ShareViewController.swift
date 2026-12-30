import Foundation
import Intents
import ObjectiveC
import SwiftUI
import UIKit
import VipiCore

/// Tracks uncommitted staged share directories inside `VipiShareExtension` so tapping Cancel,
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

    /// Guarded responder check so `UIScene` (which responds to `openURL:options:completionHandler:`
    /// with a `UISceneOpenExternalURLOptions` object rather than `NSDictionary`) is never invoked via
    /// `unsafeBitCast` on iOS 18+/27+.
    static func isSafeUIApplicationResponder(
        _ responder: UIResponder,
        applicationClass: AnyClass?
    ) -> Bool {
        guard let applicationClass else { return false }
        return !(responder is UIScene) && responder.isKind(of: applicationClass)
    }

    private func attemptOpenHostApp(url: URL, completion: @escaping @Sendable (Bool) -> Void) {
        let selector = NSSelectorFromString("openURL:options:completionHandler:")
        let applicationClass: AnyClass? = NSClassFromString("UIApplication")
        var responder: UIResponder? = self
        while let current = responder {
            if Self.isSafeUIApplicationResponder(current, applicationClass: applicationClass),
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

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var snapshot = ShareExtensionStager.loadSnapshot()
    @State private var avatarsByID: [String: Data] = [:]
    @State private var manifest: StagedShareManifest?
    @State private var rejectedReason: String?
    @State private var failed = false
    @State private var queuedNotice = false
    @State private var isDispatching = false
    @State private var sheetAppeared = false
    @State private var etiquette: ShareEtiquetteMode = .sendNow
    @State private var selectedDestination: ShareRouteDestination?
    @State private var selectedTargetID: String = "me"
    @State private var searchText = ""

    private var resolvedPreselectedTargetID: String? {
        guard let raw = preselectedTargetID?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        if raw.caseInsensitiveCompare("me") == .orderedSame { return "me" }
        return snapshot.targets.first(where: { $0.id.caseInsensitiveCompare(raw) == .orderedSame })?.id
    }

    private var orderedChoices: [ShareTargetEntry] {
        let me: ShareTargetEntry
        if let existing = snapshot.targets.first(where: { $0.isMe }) {
            me = ShareTargetEntry(
                id: existing.id,
                displayName: ShareExtensionFormatters.normalizedTargetDisplayName(existing.displayName, isMe: true),
                handle: existing.handle,
                isGroup: false,
                isMe: true,
                lastActivityMs: existing.lastActivityMs,
                avatarFileName: existing.avatarFileName
            )
        } else {
            me = ShareTargetEntry(
                id: "me",
                displayName: String(localized: "You"),
                handle: nil,
                isGroup: false,
                isMe: true
            )
        }
        let base = [me] + snapshot.targets.filter { !$0.isMe }
        guard let highlightedID = resolvedPreselectedTargetID,
            let idx = base.firstIndex(where: { $0.id == highlightedID })
        else { return base }
        var reordered = base
        let picked = reordered.remove(at: idx)
        reordered.insert(picked, at: 0)
        return reordered
    }

    private var activeTarget: ShareTargetEntry {
        orderedChoices.first(where: { $0.id == selectedTargetID })
            ?? orderedChoices.first
            ?? ShareTargetEntry(
                id: "me", displayName: String(localized: "You"), handle: nil, isGroup: false, isMe: true
            )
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

    private var activeShareDirectoryURL: URL? {
        guard let manifest, let container = ShareExtensionStager.containerURL() else { return nil }
        return container.appendingPathComponent(ShareExtensionStager.inboxDirName, isDirectory: true)
            .appendingPathComponent(manifest.id, isDirectory: true)
    }

    var body: some View {
        GeometryReader { proxy in
            ZStack(alignment: .bottom) {
                Color.black.opacity(sheetAppeared ? 0.34 : 0.0)
                    .ignoresSafeArea()
                    .onTapGesture {
                        if !isDispatching && !queuedNotice {
                            onCancel()
                        }
                    }

                sheetContainer(maxHeight: min(proxy.size.height * 0.90, 680))
                    .offset(y: sheetAppeared ? 0 : 48)
                    .opacity(sheetAppeared ? 1 : 0)
            }
            .frame(width: proxy.size.width, height: proxy.size.height, alignment: .bottom)
        }
        .tint(ShareExtensionPalette.accent)
        .onAppear {
            if reduceMotion {
                sheetAppeared = true
            } else {
                withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                    sheetAppeared = true
                }
            }
        }
        .task {
            await prepareShare()
        }
    }

    private func sheetContainer(maxHeight: CGFloat) -> some View {
        VStack(spacing: 0) {
            Capsule()
                .fill(ShareExtensionPalette.separator)
                .frame(width: 38, height: 4)
                .padding(.top, 10)
                .padding(.bottom, 8)
                .accessibilityHidden(true)

            ShareExtensionHeader(onCancel: onCancel)
                .padding(.horizontal, 18)
                .padding(.bottom, 12)

            Rectangle()
                .fill(ShareExtensionPalette.separator)
                .frame(height: 0.75)

            ScrollView(showsIndicators: true) {
                VStack(alignment: .leading, spacing: 14) {
                    contentSection
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 14)
            }
            .frame(maxHeight: maxHeight)

            if let current = manifest,
                !current.items.isEmpty,
                !queuedNotice,
                !failed,
                effectiveRejection == nil
            {
                Rectangle()
                    .fill(ShareExtensionPalette.separator)
                    .frame(height: 0.75)
                pinnedFooter(for: current)
            }
        }
        .background(
            ShareExtensionPalette.canvas,
            in: RoundedRectangle(cornerRadius: 28, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 28, style: .continuous)
                .strokeBorder(ShareExtensionPalette.separator.opacity(0.85), lineWidth: 1)
        )
        .shadow(color: Color.black.opacity(0.22), radius: 22, y: 6)
        .padding(.horizontal, 10)
        .padding(.bottom, 10)
    }

    private func pinnedFooter(for current: StagedShareManifest) -> some View {
        let dest = resolvedDestination(for: activeTarget)
        return VStack(spacing: 0) {
            ShareExtensionSendButton(
                title: ShareExtensionFormatters.ctaLabel(destination: dest, target: activeTarget),
                symbol: ShareExtensionFormatters.ctaSymbol(destination: dest),
                isBusy: isDispatching
            ) {
                dispatch(current, target: activeTarget)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 12)
        }
        .background(ShareExtensionPalette.canvas)
    }

    @ViewBuilder private var contentSection: some View {
        if queuedNotice {
            ShareExtensionStatusCard(
                symbol: "checkmark.circle.fill",
                title: "Queued for Vipi",
                detail: "Open Vipi to finish sending end-to-end encrypted."
            )
        } else if failed {
            ShareExtensionStatusCard(
                symbol: "exclamationmark.triangle.fill",
                title: "Couldn’t prepare item",
                detail: "Vipi couldn’t read the shared item. Close and try sharing it again.",
                isDestructive: true,
                actionTitle: "Close",
                action: onCancel
            )
        } else if let reason = effectiveRejection {
            rejectionCard(for: reason)
        } else if manifest == nil {
            ShareExtensionStatusCard(
                symbol: "lock.fill",
                title: "Preparing share…",
                detail: "Checking file safety and loading your contacts on device.",
                showSpinner: true
            )
        } else if let current = manifest, !current.items.isEmpty {
            ShareExtensionPreviewCard(
                manifest: current,
                shareDirectoryURL: activeShareDirectoryURL
            )
            if routing.availableDestinations.count > 1 {
                ShareExtensionDestinationBar(
                    destinations: routing.availableDestinations,
                    selected: selectedDestination ?? routing.primaryDestination
                ) { chosen in
                    selectedDestination = chosen
                }
            }
            ShareExtensionEtiquetteBar(selection: $etiquette)
            ShareExtensionRecipientList(
                choices: orderedChoices,
                avatarsByID: avatarsByID,
                selectedID: activeTarget.id,
                searchText: $searchText
            ) { target in
                let generator = UIImpactFeedbackGenerator(style: .light)
                generator.impactOccurred()
                selectedTargetID = target.id
            }
        } else {
            rejectionCard(for: "unsupported")
        }
    }

    @ViewBuilder private func rejectionCard(for reason: String) -> some View {
        switch reason {
        case "signed_out":
            ShareExtensionStatusCard(
                symbol: "person.crop.circle.badge.exclamationmark",
                title: "Sign in to share",
                detail: "Open Vipi and sign in before sharing items.",
                actionTitle: "Close",
                action: onCancel
            )
        case "guest_media_not_allowed":
            ShareExtensionStatusCard(
                symbol: "lock.shield.fill",
                title: "Sign up to share media",
                detail: "Create your account in Vipi to share files, photos, or media.",
                actionTitle: "Close",
                action: onCancel
            )
        case "file_too_large":
            ShareExtensionStatusCard(
                symbol: "externaldrive.badge.exclamationmark",
                title: "File exceeds 32 MB",
                detail: "Choose a smaller photo, clip, or document to share privately.",
                isDestructive: true,
                actionTitle: "Close",
                action: onCancel
            )
        default:
            ShareExtensionStatusCard(
                symbol: "doc.badge.ellipsis",
                title: "Unsupported item",
                detail: "This file type can’t be shared to Vipi.",
                isDestructive: true,
                actionTitle: "Close",
                action: onCancel
            )
        }
    }

    private func prepareShare() async {
        let latestSnapshot = ShareExtensionStager.loadSnapshot()
        snapshot = latestSnapshot
        if let preselected = resolvedPreselectedTargetID {
            selectedTargetID = preselected
        } else {
            selectedTargetID = "me"
        }
        let container = ShareExtensionStager.containerURL()
        let targets = latestSnapshot.targets
        async let avatarsTask = Task.detached(priority: .userInitiated) {
            ShareExtensionAvatarLoader.loadAvatars(for: targets, containerURL: container)
        }.value

        let inputItems = itemsProvider()
        do {
            let outcome = try await ShareExtensionStager.stage(
                items: inputItems,
                snapshot: latestSnapshot,
                preselectedTargetID: resolvedPreselectedTargetID
            )
            avatarsByID = await avatarsTask
            switch outcome {
            case .staged(let staged):
                tracker.recordStaged(id: staged.id)
                manifest = staged
            case .rejected(let reason):
                rejectedReason = reason
            }
        } catch {
            avatarsByID = await avatarsTask
            failed = true
        }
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
        guard !isDispatching else { return }
        isDispatching = true
        do {
            _ = try ShareExtensionStager.commitShare(
                current,
                targetID: target.id,
                etiquette: etiquette,
                destination: resolvedDestination(for: target)
            )
            tracker.markCommitted(id: current.id)
            let feedback = UINotificationFeedbackGenerator()
            feedback.notificationOccurred(.success)
            queuedNotice = true
            isDispatching = false
            onComplete(current.id, true)
        } catch {
            tracker.cleanupIfUncommitted()
            isDispatching = false
            failed = true
        }
    }
}
