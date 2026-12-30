import Foundation
import Observation
import VipiCore

/// Ownership: Root host coordinator executing every `ShareRouteDestination` staged in
/// `group.co.fallsoft.vipi.share/inbox/<id>/` and deleting staged directories strictly
/// after handoff succeeds or is dismissed.
/// Threading: `@MainActor @Observable`; file preparation runs asynchronously via
/// `AttachmentRepository` without blocking UI layout.
/// Security: Re-validates every staged manifest through `ShareTargetCore.routeShare`,
/// `ImmersionBrowserUrlPolicy.isAllowedHttpsUrl`, and path-traversal-guarded `ShareInboxStore`.
@MainActor @Observable final class ShareHostCoordinator {
    struct BrowserRoute: Identifiable, Equatable, Sendable {
        let id: UUID
        let shareID: String
        let url: URL
    }

    struct TranslateGrammarRoute: Identifiable, Equatable, Sendable {
        let id: UUID
        let shareID: String
        let text: String
        let sendTarget: ShareTargetEntry?
        let etiquette: ShareEtiquetteMode
    }

    struct OcrPhotoRoute: Identifiable, Equatable, Sendable {
        let id: UUID
        let shareID: String
        let imageURL: URL
        let filename: String
        let caption: String?
    }

    struct HistoryImportRoute: Identifiable, Equatable, Sendable {
        let id: UUID
        let shareID: String
        let fileURL: URL
        let filename: String
    }

    struct MeQuickCaptureRoute: Identifiable, Equatable, Sendable {
        let id: UUID
        let shareID: String
        let manifest: StagedShareManifest
        let resolvedFileURLs: [String: URL]
    }

    struct SpecialToolRoute: Identifiable, Equatable, Sendable {
        enum Kind: Equatable, Sendable {
            case wayfind(rawLocation: String, openableURL: URL?)
            case avatarPack(fileURL: URL?, filename: String, sizeBytes: Int64)
            case customSound(fileURL: URL?, filename: String, durationMs: Int64?, sizeBytes: Int64)
        }
        let id: UUID
        let shareID: String
        let kind: Kind
        let target: ShareTargetEntry
    }

    struct ConversationHandoff: Identifiable, Equatable, Sendable {
        enum Target: Equatable, Sendable {
            case friend(UUID)
            case group(UUID)
        }
        let id: UUID
        let shareID: String
        let target: Target
        let destination: ShareRouteDestination
        let etiquette: ShareEtiquetteMode
        let manifest: StagedShareManifest
    }

    struct QueuedSelection: Equatable, Sendable {
        let manifest: StagedShareManifest
        let target: ShareTargetEntry
        let destination: ShareRouteDestination?
        let etiquette: ShareEtiquetteMode
    }

    enum MePromotion: Equatable, Sendable {
        case ocr(shareID: String, imageURL: URL, filename: String)
        case translateGrammar(shareID: String, text: String)
        case browser(shareID: String, url: URL)
    }

    var activeBrowser: BrowserRoute?
    var activeTranslateGrammar: TranslateGrammarRoute?
    var activeOcrPhoto: OcrPhotoRoute?
    var activeHistoryImport: HistoryImportRoute?
    var activeMeCapture: MeQuickCaptureRoute?
    var activeSpecialTool: SpecialToolRoute?
    var pendingConversationHandoff: ConversationHandoff?
    var activeNotice: String?
    var isExecutingHandoff = false

    @ObservationIgnored private var queuedSelection: QueuedSelection?
    @ObservationIgnored private var queuedMePromotion: MePromotion?
    @ObservationIgnored private var activePresentedShareID: String?
    @ObservationIgnored private var activeMeCaptureShareID: String?
    @ObservationIgnored private let containerURLProvider: @Sendable () -> URL?

    init(containerURLProvider: @escaping @Sendable () -> URL? = { ShareInboxStore.defaultContainerURL() }) {
        self.containerURLProvider = containerURLProvider
    }

    var hasActivePresentation: Bool {
        activeBrowser != nil
            || activeTranslateGrammar != nil
            || activeOcrPhoto != nil
            || activeHistoryImport != nil
            || activeMeCapture != nil
            || activeSpecialTool != nil
            || pendingConversationHandoff != nil
            || isExecutingHandoff
            || activePresentedShareID != nil
            || queuedSelection != nil
    }

    func isHandlingShare(_ id: String) -> Bool {
        let activeIDs = [
            activeBrowser?.shareID,
            activeTranslateGrammar?.shareID,
            activeOcrPhoto?.shareID,
            activeHistoryImport?.shareID,
            activeMeCapture?.shareID,
            activeMeCaptureShareID,
            activeSpecialTool?.shareID,
            pendingConversationHandoff?.shareID,
            queuedSelection?.manifest.id,
            activePresentedShareID
        ].compactMap { $0 }
        return activeIDs.contains { $0.caseInsensitiveCompare(id) == .orderedSame }
    }

    func presentRejectionNotice(for reason: String) {
        activeNotice = Self.rejectionNotice(for: reason)
    }

    static func canSendToFriend(peer: UUID, account: UUID, chat: ChatSession) -> Bool {
        peer != account
            && !chat.closed
            && chat.isTrustedLive(peer)
            && !chat.isMessageRequest(peer)
            && !chat.blockedPeers.contains(peer)
            && !chat.changedIdentities.contains(peer)
    }

    static func canSendToGroup(groupID: UUID, groups: GroupsSession?) -> Bool {
        guard let groups, !groups.closed,
            let group = groups.snapshot(groupID),
            groups.isActive(groupID),
            group.role(for: groups.account) != nil
        else { return false }
        return true
    }

    static func resolveDirectEtiquette(
        mode: ShareEtiquetteMode,
        nowMs: Int64,
        senderTz: String = TimeZone.current.identifier,
        peerRoutineHint: PeerRoutineHint?,
        peerTimezoneID: String?
    ) -> (silent: Bool, payload: EtiquettePayload?) {
        switch mode {
        case .sendNow:
            return (false, nil)
        case .sendQuietly:
            return (true, EtiquettePayload(mode: .silent))
        case .nextOpenWindow:
            if let validHint = peerRoutineHint?.validated(), validHint.enabled, validHint.tz != nil {
                let slot = EtiquetteSlotResolver.resolveBucket(
                    bucket: .nextOpen,
                    nowMs: nowMs,
                    senderTz: senderTz,
                    peerRoutineHint: validHint,
                    peerTimezoneId: peerTimezoneID
                )
                let payload = EtiquettePayload(
                    mode: .defer,
                    bucket: .nextOpen,
                    deliverAlertAtMs: slot.deliverAlertAtMs,
                    targetTz: slot.targetTz
                )
                return (false, payload)
            }
            return (true, EtiquettePayload(mode: .silent))
        }
    }

    static func resolveGroupEtiquette(
        mode: ShareEtiquetteMode,
        isGroupV2: Bool
    ) -> (silent: Bool, payload: EtiquettePayload?) {
        switch mode {
        case .sendNow:
            return (false, nil)
        case .sendQuietly:
            return (true, EtiquettePayload(mode: .silent))
        case .nextOpenWindow:
            if isGroupV2 {
                return (false, EtiquettePayload(mode: .defer, bucket: .nextOpen))
            }
            return (true, EtiquettePayload(mode: .silent))
        }
    }

    func markSheetPresented(shareID: String) {
        activePresentedShareID = shareID
    }

    func queueSelection(
        manifest: StagedShareManifest, target: ShareTargetEntry,
        destination: ShareRouteDestination?, etiquette: ShareEtiquetteMode
    ) {
        queuedSelection = QueuedSelection(
            manifest: manifest, target: target, destination: destination, etiquette: etiquette)
    }

    func handleDestinationSheetDismissed(isSignedIn: Bool, isGuest: Bool) {
        if let queued = queuedSelection {
            queuedSelection = nil
            activePresentedShareID = nil
            execute(
                manifest: queued.manifest, target: queued.target, destination: queued.destination,
                etiquette: queued.etiquette, isSignedIn: isSignedIn, isGuest: isGuest)
        } else if let dismissedID = activePresentedShareID {
            activePresentedShareID = nil
            deleteShare(dismissedID)
        }
    }

    func cancelPresentedShare(id: String) {
        queuedSelection = nil
        activePresentedShareID = nil
        deleteShare(id)
    }

    func execute(
        manifest: StagedShareManifest, target: ShareTargetEntry, destination: ShareRouteDestination?,
        etiquette: ShareEtiquetteMode, isSignedIn: Bool, isGuest: Bool
    ) {
        let routing = ShareTargetCore.routeShare(
            items: manifest.items.map(\.descriptor), isGuest: isGuest, isSignedIn: isSignedIn)
        if let reason = routing.rejectedReason {
            deleteShare(manifest.id)
            activeNotice = Self.rejectionNotice(for: reason)
            return
        }
        guard let resolved = destination ?? manifest.destination ?? routing.primaryDestination else {
            deleteShare(manifest.id)
            activeNotice = String(localized: "This file type can’t be shared to Vipi.")
            return
        }
        switch resolved {
        case .immersionBrowser:
            routeImmersionBrowser(manifest: manifest)
        case .translateGrammar:
            routeTranslateGrammar(manifest: manifest, target: target, etiquette: etiquette)
        case .ocrPhoto:
            routeOcrPhoto(manifest: manifest)
        case .importHistory:
            routeHistoryImport(manifest: manifest)
        case .wayfind:
            routeWayfind(manifest: manifest, target: target)
        case .importAvatarPack:
            routeAvatarPack(manifest: manifest, target: target)
        case .customSoundCandidate:
            routeCustomSound(manifest: manifest, target: target)
        case .encryptedFile, .chatMedia, .voiceMessage:
            routeConversationOrMe(manifest: manifest, target: target, destination: resolved, etiquette: etiquette)
        }
    }

    func handoffTextToConversation(
        shareID: String, text: String, target: ShareTargetEntry, etiquette: ShareEtiquetteMode
    ) {
        guard !target.isMe, let uuid = UUID(uuidString: target.id) else {
            deleteShare(shareID)
            return
        }
        let descriptor = ShareItemDescriptor(
            kind: .text, mimeType: "text/plain", filename: "shared.txt",
            sizeBytes: Int64(text.utf8.count), textOrURL: text)
        let manifest = StagedShareManifest(
            id: shareID, createdAtMs: Int64(Date().timeIntervalSince1970 * 1000),
            selectedTargetID: target.id, etiquette: etiquette, destination: .chatMedia,
            items: [StagedShareItem(relativePath: nil, descriptor: descriptor)])
        pendingConversationHandoff = ConversationHandoff(
            id: UUID(), shareID: shareID, target: target.isGroup ? .group(uuid) : .friend(uuid),
            destination: .chatMedia, etiquette: etiquette, manifest: manifest)
    }

    func completeConversationHandoff(
        _ handoff: ConversationHandoff, chat: ChatSession, groups: GroupsSession?
    ) async {
        guard !isExecutingHandoff else { return }
        if pendingConversationHandoff?.id == handoff.id { pendingConversationHandoff = nil }
        isExecutingHandoff = true
        defer { isExecutingHandoff = false }

        guard !chat.closed, let account = chat.profile?.id else {
            deleteShare(handoff.shareID)
            activeNotice = String(localized: "Sign in to Vipi to share items.")
            return
        }
        let fileItems = handoff.manifest.items.filter { $0.relativePath != nil }
        let combinedText = handoff.manifest.items.compactMap { item -> String? in
            let trimmed = item.descriptor.textOrURL?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            return trimmed.isEmpty ? nil : trimmed
        }.joined(separator: "\n")

        switch handoff.target {
        case .friend(let peer):
            await executeFriendHandoff(
                handoff: handoff, peer: peer, account: account, fileItems: fileItems,
                combinedText: combinedText, chat: chat)
        case .group(let groupID):
            await executeGroupHandoff(
                handoff: handoff, groupID: groupID, account: account, fileItems: fileItems,
                combinedText: combinedText, groups: groups)
        }
    }

    func dismissBrowser() {
        guard let route = activeBrowser else { return }
        activeBrowser = nil
        deleteShare(route.shareID)
    }

    func dismissTranslateGrammar(preserveShare: Bool = false) {
        guard let route = activeTranslateGrammar else { return }
        activeTranslateGrammar = nil
        if !preserveShare { deleteShare(route.shareID) }
    }

    func dismissOcrPhoto() {
        guard let route = activeOcrPhoto else { return }
        activeOcrPhoto = nil
        deleteShare(route.shareID)
    }

    func dismissHistoryImport() {
        guard let route = activeHistoryImport else { return }
        activeHistoryImport = nil
        deleteShare(route.shareID)
    }

    func queueMePromotion(_ promotion: MePromotion) {
        queuedMePromotion = promotion
        activeMeCaptureShareID = nil
        activeMeCapture = nil
    }

    func handleMeCaptureDismissed() {
        if let promotion = queuedMePromotion {
            queuedMePromotion = nil
            applyMePromotion(promotion)
            return
        }
        if let shareID = activeMeCapture?.shareID ?? activeMeCaptureShareID {
            activeMeCapture = nil
            activeMeCaptureShareID = nil
            deleteShare(shareID)
        }
    }

    func dismissMeCapture(preserveShare: Bool = false) {
        guard let shareID = activeMeCapture?.shareID ?? activeMeCaptureShareID else { return }
        activeMeCapture = nil
        activeMeCaptureShareID = nil
        if !preserveShare { deleteShare(shareID) }
    }

    func dismissSpecialTool(preserveShare: Bool = false) {
        guard let route = activeSpecialTool else { return }
        activeSpecialTool = nil
        if !preserveShare { deleteShare(route.shareID) }
    }

    func reset() {
        let shareIDs = [
            activeBrowser?.shareID, activeTranslateGrammar?.shareID, activeOcrPhoto?.shareID,
            activeHistoryImport?.shareID, activeMeCapture?.shareID, activeMeCaptureShareID,
            activeSpecialTool?.shareID, pendingConversationHandoff?.shareID,
            queuedSelection?.manifest.id, activePresentedShareID
        ].compactMap { $0 }
        activeBrowser = nil
        activeTranslateGrammar = nil
        activeOcrPhoto = nil
        activeHistoryImport = nil
        activeMeCapture = nil
        activeMeCaptureShareID = nil
        activeSpecialTool = nil
        pendingConversationHandoff = nil
        queuedSelection = nil
        queuedMePromotion = nil
        activePresentedShareID = nil
        activeNotice = nil
        for id in Set(shareIDs) { deleteShare(id) }
    }

    static func attachmentKind(for item: StagedShareItem, destination: ShareRouteDestination) -> AttachmentKind {
        if destination == .encryptedFile { return .file }
        switch item.descriptor.kind {
        case .image: return .photo
        case .video: return .video
        case .audio: return destination == .voiceMessage ? .voice : .file
        case .file, .historyBackup, .avatarPack, .url, .text, .location: return .file
        }
    }

    static func safeMapsURL(for raw: String) -> URL? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if trimmed.lowercased().hasPrefix("geo:") {
            let body = String(trimmed.dropFirst(4))
                .split(separator: "?", maxSplits: 1)[0]
                .split(separator: ";", maxSplits: 1)[0]
            let parts = body.split(separator: ",")
            guard parts.count >= 2, let lat = Double(parts[0]), let lon = Double(parts[1]),
                lat >= -90, lat <= 90, lon >= -180, lon <= 180
            else { return nil }
            return URL(string: "https://maps.apple.com/?ll=\(lat),\(lon)")
        }
        guard ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(trimmed) else { return nil }
        return URL(string: trimmed)
    }

    private func routeImmersionBrowser(manifest: StagedShareManifest) {
        let raw =
            manifest.items.compactMap(\.descriptor.textOrURL)
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .first(where: { !$0.isEmpty }) ?? ""
        guard ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(raw), let url = URL(string: raw) else {
            deleteShare(manifest.id)
            activeNotice = String(localized: "Only secure HTTPS pages open in Vipi’s browser.")
            return
        }
        activeBrowser = BrowserRoute(id: UUID(), shareID: manifest.id, url: url)
    }

    private func routeTranslateGrammar(
        manifest: StagedShareManifest, target: ShareTargetEntry, etiquette: ShareEtiquetteMode
    ) {
        let combined = manifest.items.compactMap(\.descriptor.textOrURL)
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .joined(separator: "\n")
        guard !combined.isEmpty else {
            deleteShare(manifest.id)
            activeNotice = String(localized: "Couldn’t read the shared item. Try again.")
            return
        }
        activeTranslateGrammar = TranslateGrammarRoute(
            id: UUID(), shareID: manifest.id, text: combined,
            sendTarget: target.isMe ? nil : target, etiquette: etiquette)
    }

    private func routeOcrPhoto(manifest: StagedShareManifest) {
        guard let item = manifest.items.first(where: { $0.descriptor.kind == .image && $0.relativePath != nil }),
            let rel = item.relativePath,
            let fileURL = resolveExistingFile(shareID: manifest.id, relativePath: rel)
        else {
            deleteShare(manifest.id)
            activeNotice = String(localized: "Couldn’t read the shared item. Try again.")
            return
        }
        let caption = manifest.items.first(where: { $0.descriptor.kind == .text })?.descriptor.textOrURL
        activeOcrPhoto = OcrPhotoRoute(
            id: UUID(), shareID: manifest.id, imageURL: fileURL,
            filename: item.descriptor.filename, caption: caption)
    }

    private func routeHistoryImport(manifest: StagedShareManifest) {
        guard
            let item = manifest.items.first(where: { $0.descriptor.kind == .historyBackup && $0.relativePath != nil }),
            let rel = item.relativePath,
            let fileURL = resolveExistingFile(shareID: manifest.id, relativePath: rel)
        else {
            deleteShare(manifest.id)
            activeNotice = String(localized: "Couldn’t read the shared item. Try again.")
            return
        }
        activeHistoryImport = HistoryImportRoute(
            id: UUID(), shareID: manifest.id, fileURL: fileURL, filename: item.descriptor.filename)
    }

    private func routeWayfind(manifest: StagedShareManifest, target: ShareTargetEntry) {
        let raw =
            manifest.items.compactMap(\.descriptor.textOrURL)
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .first(where: { !$0.isEmpty }) ?? ""
        guard !raw.isEmpty else {
            deleteShare(manifest.id)
            activeNotice = String(localized: "Couldn’t read the shared item. Try again.")
            return
        }
        activeSpecialTool = SpecialToolRoute(
            id: UUID(), shareID: manifest.id,
            kind: .wayfind(rawLocation: raw, openableURL: Self.safeMapsURL(for: raw)), target: target)
    }

    private func routeAvatarPack(manifest: StagedShareManifest, target: ShareTargetEntry) {
        guard let item = manifest.items.first else {
            deleteShare(manifest.id)
            return
        }
        let url = item.relativePath.flatMap { resolveExistingFile(shareID: manifest.id, relativePath: $0) }
        activeSpecialTool = SpecialToolRoute(
            id: UUID(), shareID: manifest.id,
            kind: .avatarPack(fileURL: url, filename: item.descriptor.filename, sizeBytes: item.descriptor.sizeBytes),
            target: target)
    }

    private func routeCustomSound(manifest: StagedShareManifest, target: ShareTargetEntry) {
        guard let item = manifest.items.first else {
            deleteShare(manifest.id)
            return
        }
        let url = item.relativePath.flatMap { resolveExistingFile(shareID: manifest.id, relativePath: $0) }
        activeSpecialTool = SpecialToolRoute(
            id: UUID(), shareID: manifest.id,
            kind: .customSound(
                fileURL: url, filename: item.descriptor.filename,
                durationMs: item.descriptor.durationMs, sizeBytes: item.descriptor.sizeBytes),
            target: target)
    }

    private func routeConversationOrMe(
        manifest: StagedShareManifest, target: ShareTargetEntry,
        destination: ShareRouteDestination, etiquette: ShareEtiquetteMode
    ) {
        if target.isMe || target.id.caseInsensitiveCompare("me") == .orderedSame {
            var resolved: [String: URL] = [:]
            for item in manifest.items {
                if let rel = item.relativePath, let url = resolveExistingFile(shareID: manifest.id, relativePath: rel) {
                    resolved[rel] = url
                }
            }
            activeMeCaptureShareID = manifest.id
            activeMeCapture = MeQuickCaptureRoute(
                id: UUID(), shareID: manifest.id, manifest: manifest, resolvedFileURLs: resolved)
            return
        }
        guard let uuid = UUID(uuidString: target.id) else {
            deleteShare(manifest.id)
            activeNotice = String(localized: "Couldn’t read the shared item. Try again.")
            return
        }
        pendingConversationHandoff = ConversationHandoff(
            id: UUID(), shareID: manifest.id, target: target.isGroup ? .group(uuid) : .friend(uuid),
            destination: destination, etiquette: etiquette, manifest: manifest)
    }

    private func applyMePromotion(_ promotion: MePromotion) {
        switch promotion {
        case .ocr(let shareID, let imageURL, let filename):
            activeOcrPhoto = OcrPhotoRoute(
                id: UUID(), shareID: shareID, imageURL: imageURL, filename: filename, caption: nil)
        case .translateGrammar(let shareID, let text):
            activeTranslateGrammar = TranslateGrammarRoute(
                id: UUID(), shareID: shareID, text: text, sendTarget: nil, etiquette: .sendNow)
        case .browser(let shareID, let url):
            if ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url.absoluteString) {
                activeBrowser = BrowserRoute(id: UUID(), shareID: shareID, url: url)
            } else {
                deleteShare(shareID)
                activeNotice = String(localized: "Only secure HTTPS pages open in Vipi’s browser.")
            }
        }
    }

    private func executeFriendHandoff(
        handoff: ConversationHandoff, peer: UUID, account: UUID, fileItems: [StagedShareItem],
        combinedText: String, chat: ChatSession
    ) async {
        guard peer != account else {
            deleteShare(handoff.shareID)
            activeNotice = String(localized: "Attachments aren’t available for this chat right now.")
            return
        }
        guard !chat.blockedPeers.contains(peer) else {
            deleteShare(handoff.shareID)
            activeNotice = String(localized: "Unblock this person to send a new message.")
            return
        }
        guard !chat.changedIdentities.contains(peer) else {
            deleteShare(handoff.shareID)
            activeNotice = String(
                localized: "Review this friend’s changed encryption keys before sending another message.")
            return
        }
        guard chat.isTrustedLive(peer), !chat.isMessageRequest(peer) else {
            deleteShare(handoff.shareID)
            activeNotice = String(localized: "Attachments aren’t available for this chat right now.")
            return
        }
        let resolvedEtiquette = Self.resolveDirectEtiquette(
            mode: handoff.etiquette,
            nowMs: chat.now,
            senderTz: TimeZone.current.identifier,
            peerRoutineHint: chat.peerRoutineHint(direct: peer),
            peerTimezoneID: chat.peerTimezoneHint(direct: peer)?.tz
        )
        do {
            if !fileItems.isEmpty {
                let repository = try AttachmentRepository(account: account)
                let manifests = try await prepareAttachments(
                    items: fileItems, shareID: handoff.shareID,
                    destination: handoff.destination, repository: repository)
                do {
                    let caption = Self.captionText(combinedText: combinedText, attachments: manifests)
                    _ = try chat.sendAttachments(
                        caption,
                        peer: peer,
                        attachments: manifests,
                        silent: resolvedEtiquette.silent,
                        etiquette: resolvedEtiquette.payload
                    )
                } catch {
                    for manifest in manifests { repository.discardPrepared(manifest) }
                    throw error
                }
            } else if !combinedText.isEmpty {
                _ = try chat.send(
                    combinedText,
                    peer: peer,
                    silent: resolvedEtiquette.silent,
                    etiquette: resolvedEtiquette.payload
                )
            }
            deleteShare(handoff.shareID)
            Task { await chat.synchronize() }
        } catch is CancellationError {
            return
        } catch {
            deleteShare(handoff.shareID)
            activeNotice = Self.attachmentFailureMessage(error)
        }
    }

    private func executeGroupHandoff(
        handoff: ConversationHandoff, groupID: UUID, account: UUID, fileItems: [StagedShareItem],
        combinedText: String, groups: GroupsSession?
    ) async {
        guard let groups, Self.canSendToGroup(groupID: groupID, groups: groups),
            let group = groups.snapshot(groupID)
        else {
            deleteShare(handoff.shareID)
            activeNotice = String(localized: "Attachments aren’t available for this chat right now.")
            return
        }
        let resolvedEtiquette = Self.resolveGroupEtiquette(
            mode: handoff.etiquette,
            isGroupV2: group.isV2
        )
        do {
            if !fileItems.isEmpty {
                let repository = try AttachmentRepository(account: account)
                let manifests = try await prepareAttachments(
                    items: fileItems, shareID: handoff.shareID,
                    destination: handoff.destination, repository: repository)
                let caption = Self.captionText(combinedText: combinedText, attachments: manifests)
                let sent = await groups.send(
                    group,
                    text: caption,
                    silent: resolvedEtiquette.silent,
                    etiquette: resolvedEtiquette.payload,
                    attachments: manifests
                )
                if !sent {
                    for manifest in manifests { repository.discardPrepared(manifest) }
                    deleteShare(handoff.shareID)
                    activeNotice = groups.notice ?? String(localized: "Couldn’t prepare this attachment. Try again.")
                    return
                }
            } else if !combinedText.isEmpty {
                let sent = await groups.send(
                    group,
                    text: combinedText,
                    silent: resolvedEtiquette.silent,
                    etiquette: resolvedEtiquette.payload
                )
                if !sent {
                    deleteShare(handoff.shareID)
                    activeNotice = groups.notice ?? String(localized: "Couldn’t read the shared item. Try again.")
                    return
                }
            }
            deleteShare(handoff.shareID)
        } catch is CancellationError {
            return
        } catch {
            deleteShare(handoff.shareID)
            activeNotice = Self.attachmentFailureMessage(error)
        }
    }

    func prepareAttachments(
        items: [StagedShareItem], shareID: String,
        destination: ShareRouteDestination, repository: AttachmentRepository
    ) async throws -> [AttachmentManifest] {
        var prepared: [AttachmentManifest] = []
        do {
            for item in items {
                guard let rel = item.relativePath,
                    let source = resolveExistingFile(shareID: shareID, relativePath: rel)
                else { throw MediaCryptography.Failure.invalidFile }
                let kind = Self.attachmentKind(for: item, destination: destination)
                let manifest: AttachmentManifest
                if kind == .voice {
                    do {
                        manifest = try await repository.prepare(
                            source: source, kind: .voice,
                            displayFilename: item.descriptor.filename, declaredMime: item.descriptor.mimeType)
                    } catch {
                        manifest = try await repository.prepare(
                            source: source, kind: .file,
                            displayFilename: item.descriptor.filename, declaredMime: item.descriptor.mimeType)
                    }
                } else {
                    manifest = try await repository.prepare(
                        source: source, kind: kind,
                        displayFilename: item.descriptor.filename, declaredMime: item.descriptor.mimeType)
                }
                prepared.append(manifest)
            }
            return prepared
        } catch {
            for manifest in prepared { repository.discardPrepared(manifest) }
            throw error
        }
    }

    private func resolveExistingFile(shareID: String, relativePath: String) -> URL? {
        guard
            let url = ShareInboxStore.stagedFileURL(
                shareID: shareID, relativePath: relativePath, containerURL: containerURLProvider()),
            FileManager.default.fileExists(atPath: url.path)
        else { return nil }
        return url
    }

    private func deleteShare(_ id: String) {
        ShareInboxStore.deleteShare(id: id, containerURL: containerURLProvider())
    }

    private static func captionText(combinedText: String, attachments: [AttachmentManifest]) -> String {
        if !combinedText.isEmpty { return combinedText }
        guard let first = attachments.first else { return String(localized: "Attachment") }
        switch first.kind {
        case .photo: return String(localized: "Photo")
        case .video: return String(localized: "Video")
        case .voice: return String(localized: "Voice message")
        case .file: return first.filename
        }
    }

    static func attachmentFailureMessage(_ error: Error) -> String {
        if let mediaFailure = error as? MediaCryptography.Failure {
            switch mediaFailure {
            case .tooLarge:
                return String(localized: "Files must be 32 MB or smaller.")
            case .invalidFile, .invalidManifest, .authentication:
                return String(localized: "Couldn’t prepare this attachment. Try again.")
            }
        }
        if let serviceFailure = error as? ServiceFailure, serviceFailure.code == "media_not_enabled" {
            return String(localized: "Attachments aren’t available for this chat right now.")
        }
        if error is CocoaError {
            return String(localized: "Couldn’t prepare this attachment. Try again.")
        }
        return ChatSession.explanation(error)
    }

    private static func rejectionNotice(for reason: String) -> String {
        switch reason {
        case "signed_out": return String(localized: "Sign in to Vipi to share items.")
        case "guest_media_not_allowed": return String(localized: "Create your account to share files or media.")
        case "file_too_large": return String(localized: "Files must be 32 MB or smaller.")
        default: return String(localized: "This file type can’t be shared to Vipi.")
        }
    }
}
