import CoreGraphics
import Observation
import SwiftUI
import VipiCore

@MainActor @Observable final class ChatMediaDrawerModel {
    let vault: MessageVault
    let ref: ConversationRef
    let blockedSenders: Set<UUID>

    private(set) var counts = DrawerCategoryCounts()
    var selectedBucket: DrawerBucket? = nil
    var showingSaved = false
    var showingPlans = false
    var searchQuery = ""
    private(set) var entries: [DrawerIndexEntry] = []
    private(set) var savedMessages: [SavedMessageRecord] = []
    var planItems: [CollabPlanDrawerItem] = []
    private(set) var searchResults: [DrawerIndexEntry] = []
    private(set) var hasMore = false
    private(set) var loadingPage = false
    private(set) var searching = false
    private(set) var backfilling = false
    private(set) var loadedInitial = false

    @ObservationIgnored private var nextCursor: DrawerPageCursor?
    @ObservationIgnored private var backfillTask: Task<Void, Never>?
    @ObservationIgnored private var searchTask: Task<Void, Never>?

    init(vault: MessageVault, ref: ConversationRef, blockedSenders: Set<UUID> = []) {
        self.vault = vault
        self.ref = ref
        self.blockedSenders = blockedSenders
    }

    var isSearching: Bool {
        !searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var displayedEntries: [DrawerIndexEntry] {
        if !isSearching { return entries }
        if !searchResults.isEmpty || !searching {
            return searchResults
        }
        let query = searchQuery
        return entries.filter {
            SmartLinkClassifier.matches(
                query: query,
                title: $0.title,
                host: $0.host,
                serviceLabel: $0.serviceLabel,
                subtype: $0.subtype,
                snippet: $0.snippet)
        }
    }

    var displayedSavedMessages: [SavedMessageRecord] {
        guard isSearching else { return savedMessages }
        return savedMessages.filter {
            BilingualSearchMatcher.matches(query: searchQuery, original: $0.excerpt, translated: nil)
        }
    }

    var visibleBuckets: [DrawerBucket] {
        DrawerBucket.allCases.filter { counts[$0] > 0 || selectedBucket == $0 }
    }

    func reloadSaved() {
        savedMessages = (try? SavedMessageStore.loadSaved(vault, ref: ref, blockedSenders: blockedSenders)) ?? []
    }

    func selectSaved() {
        showingSaved = true
        showingPlans = false
        selectedBucket = nil
        reloadSaved()
    }

    func unsave(_ record: SavedMessageRecord) {
        try? SavedMessageStore.unsave(vault, ref: ref, messageID: record.messageID)
        reloadSaved()
    }

    func start() {
        // Paint category chips & counts in 1 vault read before paging or backfilling.
        if let initialCounts = try? ChatMediaDrawerStore.loadCounts(vault, ref: ref) {
            counts = initialCounts
        }
        reloadSaved()
        reloadPlans()
        reloadCurrentPage()
        loadedInitial = true

        guard !counts.backfillDone else { return }
        backfillTask?.cancel()
        backfilling = true
        let vaultRef = vault
        let conversationRef = ref
        backfillTask = Task { [weak self] in
            do {
                let finalCounts = try await ChatMediaDrawerStore.backfillConversation(
                    vaultRef,
                    ref: conversationRef,
                    chunkSize: ChatMediaDrawerStore.backfillChunkSize
                ) { [weak self] step in
                    await MainActor.run {
                        guard let self else { return }
                        self.counts = step.counts
                        if step.newlyIndexed > 0 {
                            self.reloadCurrentPage()
                            if self.isSearching { self.scheduleSearch() }
                        }
                    }
                }
                guard !Task.isCancelled else { return }
                self?.counts = finalCounts
                self?.backfilling = false
                self?.reloadCurrentPage()
                if self?.isSearching == true { self?.scheduleSearch() }
            } catch {
                self?.backfilling = false
            }
        }
    }

    func selectBucket(_ bucket: DrawerBucket?) {
        guard showingSaved || showingPlans || selectedBucket != bucket else { return }
        showingSaved = false
        showingPlans = false
        selectedBucket = bucket
        reloadCurrentPage()
        if isSearching {
            scheduleSearch()
        }
    }

    func reloadCurrentPage() {
        nextCursor = nil
        hasMore = false
        loadingPage = true
        defer { loadingPage = false }
        guard
            let page = try? ChatMediaDrawerStore.loadPage(
                vault, ref: ref, bucket: selectedBucket, after: nil, limit: ChatMediaDrawerStore.defaultPageSize)
        else {
            entries = []
            return
        }
        entries = filterBlocked(page.entries)
        nextCursor = page.nextCursor
        hasMore = page.hasMore
    }

    func loadMoreIfNeeded(for item: DrawerIndexEntry) {
        guard !isSearching, hasMore, !loadingPage, let cursor = nextCursor else { return }
        guard entries.last?.id == item.id else { return }
        loadingPage = true
        defer { loadingPage = false }
        guard
            let page = try? ChatMediaDrawerStore.loadPage(
                vault, ref: ref, bucket: selectedBucket, after: cursor, limit: ChatMediaDrawerStore.defaultPageSize)
        else {
            hasMore = false
            return
        }
        let existing = Set(entries.map(\.id))
        let fresh = filterBlocked(page.entries).filter { !existing.contains($0.id) }
        entries.append(contentsOf: fresh)
        nextCursor = page.nextCursor
        hasMore = page.hasMore
    }

    func scheduleSearch() {
        searchTask?.cancel()
        let query = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else {
            searching = false
            searchResults = []
            return
        }
        searching = true
        let vaultRef = vault
        let conversationRef = ref
        let bucket = selectedBucket
        let blocked = blockedSenders
        searchTask = Task { [weak self] in
            do {
                try await Task.sleep(for: .milliseconds(90))
                try Task.checkCancellation()
                let matches = try await ChatMediaDrawerStore.search(
                    vaultRef,
                    ref: conversationRef,
                    bucket: bucket,
                    query: query,
                    blockedSenders: blocked)
                try Task.checkCancellation()
                guard let self, self.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines) == query else {
                    return
                }
                self.searchResults = matches
                self.searching = false
            } catch {
                if !Task.isCancelled {
                    self?.searching = false
                }
            }
        }
    }

    func teardown() {
        backfillTask?.cancel()
        backfillTask = nil
        searchTask?.cancel()
        searchTask = nil
    }

    private func filterBlocked(_ items: [DrawerIndexEntry]) -> [DrawerIndexEntry] {
        guard !blockedSenders.isEmpty else { return items }
        return items.filter { entry in
            guard let sender = entry.senderID else { return true }
            return !blockedSenders.contains(sender)
        }
    }
}

private struct DrawerAttachmentPresentation: Identifiable {
    let id: String
    let entry: DrawerIndexEntry
    let manifest: AttachmentManifest
}

struct ChatMediaDrawerView: View {
    let vault: MessageVault
    let ref: ConversationRef
    let isTrusted: Bool
    let isGroup: Bool
    let blockedSenders: Set<UUID>
    let senderName: (DrawerIndexEntry) -> String
    var canOpenAttachment = true
    var loadPhoto: ((AttachmentManifest) async throws -> CGImage)? = nil
    var openMedia: ((AttachmentManifest) async throws -> URL)? = nil
    var collabContext: CollabConversationContext? = nil
    let onJumpToMessage: (UUID, Int64) -> Void
    var showsCloseButton = true
    var setsNavigationTitle = true

    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @Environment(\.openInImmersionBrowser) private var openInImmersionBrowser
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var model: ChatMediaDrawerModel
    @State private var activePhoto: DrawerAttachmentPresentation?
    @State private var activeMedia: DrawerAttachmentPresentation?
    @State private var activeFile: DrawerAttachmentPresentation?

    init(
        vault: MessageVault,
        ref: ConversationRef,
        isTrusted: Bool,
        isGroup: Bool,
        blockedSenders: Set<UUID> = [],
        senderName: @escaping (DrawerIndexEntry) -> String,
        canOpenAttachment: Bool = true,
        loadPhoto: ((AttachmentManifest) async throws -> CGImage)? = nil,
        openMedia: ((AttachmentManifest) async throws -> URL)? = nil,
        collabContext: CollabConversationContext? = nil,
        onJumpToMessage: @escaping (UUID, Int64) -> Void,
        showsCloseButton: Bool = true,
        setsNavigationTitle: Bool = true
    ) {
        self.vault = vault
        self.ref = ref
        self.isTrusted = isTrusted
        self.isGroup = isGroup
        self.blockedSenders = blockedSenders
        self.senderName = senderName
        self.canOpenAttachment = canOpenAttachment
        self.loadPhoto = loadPhoto
        self.openMedia = openMedia
        self.collabContext = collabContext
        self.onJumpToMessage = onJumpToMessage
        self.showsCloseButton = showsCloseButton
        self.setsNavigationTitle = setsNavigationTitle
        _model = State(initialValue: ChatMediaDrawerModel(vault: vault, ref: ref, blockedSenders: blockedSenders))
    }

    var body: some View {
        Group {
            if isTrusted {
                drawerContent
            } else {
                VStack(spacing: 12) {
                    Image(systemName: "lock.shield")
                        .font(.title2)
                        .foregroundStyle(VipiDesign.secondary)
                        .accessibilityLabel("Conversation locked until accepted")
                    Text("Accept this conversation to browse shared media and links.")
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                        .multilineTextAlignment(.center)
                }
                .padding(28)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(VipiDesign.canvas)
            }
        }
        .optionalInlineNavigationTitle(
            isGroup ? String(localized: "Shared links & media") : String(localized: "Shared media & links"),
            enabled: setsNavigationTitle
        )
        .toolbar {
            if showsCloseButton {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                        .accessibilityIdentifier("drawer-done-button")
                }
            }
        }
        .fullScreenCover(item: $activePhoto) { item in
            if let loadPhoto {
                FullScreenPhotoViewer(
                    load: { try await loadPhoto(item.manifest) },
                    senderName: senderName(item.entry),
                    timestamp: Date(timeIntervalSince1970: Double(item.entry.timestampMs) / 1000),
                    caption: item.entry.title == "Photo" ? nil : item.entry.title
                ) {
                    Button {
                        let targetID = item.entry.messageID
                        let targetTs = item.entry.timestampMs
                        activePhoto = nil
                        Task { @MainActor in
                            await Task.yield()
                            onJumpToMessage(targetID, targetTs)
                        }
                    } label: {
                        Label("Chat", systemImage: "arrow.uturn.backward")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(.ultraThinMaterial, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Jump to photo in chat")
                } viewportOverlay: { _, _ in
                    EmptyView()
                }
            }
        }
        .sheet(item: $activeMedia) { item in
            if let openMedia {
                DrawerMediaPlayerSheet(
                    manifest: item.manifest,
                    isVideo: item.manifest.kind == .video,
                    openMedia: { try await openMedia(item.manifest) }
                )
            }
        }
        .sheet(item: $activeFile) { item in
            if let openMedia {
                SafeEncryptedFilePreviewSheet(
                    manifest: item.manifest,
                    load: { try await openMedia(item.manifest) }
                )
            }
        }
        .onAppear {
            guard isTrusted else { return }
            model.start()
        }
        .onDisappear { model.teardown() }
        .onChange(of: model.searchQuery) { _, _ in model.scheduleSearch() }
        .accessibilityIdentifier("chat-media-drawer")
    }

    private var drawerContent: some View {
        VStack(spacing: 0) {
            searchBar
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, 8)

            categoryChipStrip
                .padding(.bottom, 8)

            Divider().overlay(VipiDesign.separator)

            ScrollView {
                LazyVStack(spacing: 10) {
                    if model.backfilling {
                        HStack(spacing: 8) {
                            ProgressView()
                                .controlSize(.small)
                                .tint(VipiDesign.accent)
                            Text("Indexing older messages on this device…")
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                            Spacer(minLength: 0)
                        }
                        .padding(.horizontal, 4)
                        .padding(.top, 4)
                    }

                    if model.showingPlans {
                        DrawerPlansSection(
                            items: model.displayedPlans, isSearching: model.isSearching,
                            searchQuery: model.searchQuery, collabContext: collabContext,
                            onReload: { model.reloadPlans() }
                        )
                    } else if model.showingSaved {
                        DrawerSavedMessagesList(
                            records: model.displayedSavedMessages,
                            isSearching: model.isSearching,
                            searchQuery: model.searchQuery,
                            senderName: { senderName($0.drawerSenderProbe()) },
                            onJump: { onJumpToMessage($0.messageID, $0.messageTimestampMs) },
                            onUnsave: { record in
                                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                                    model.unsave(record)
                                }
                            }
                        )
                    } else {
                        let items = model.displayedEntries
                        if items.isEmpty {
                            emptyState
                        } else if model.selectedBucket == .photos && !isGroup {
                            photoGrid(items)
                        } else {
                            entriesList(items)
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .background(VipiDesign.canvas)
    }

    private var searchBar: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
                .accessibilityHidden(true)

            TextField(
                String(localized: "Search links, places, voice notes"),
                text: $model.searchQuery
            )
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .font(.subheadline)
            .foregroundStyle(VipiDesign.ink)
            .accessibilityIdentifier("drawer-search-field")

            if !model.searchQuery.isEmpty {
                Button {
                    model.searchQuery = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(minWidth: 36, minHeight: 36)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Clear search")
            }
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 42)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
    }

    private var categoryChipStrip: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                filterChip(
                    title: String(localized: "All"),
                    symbol: nil,
                    count: model.counts.totalCount,
                    selected: !model.showingSaved && !model.showingPlans && model.selectedBucket == nil,
                    id: "all"
                ) {
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                        model.selectBucket(nil)
                    }
                }

                if showsCloseButton {
                    filterChip(
                        title: String(localized: "Plans"),
                        symbol: "calendar.badge.checkmark",
                        count: model.planItems.count,
                        selected: model.showingPlans,
                        id: "plans"
                    ) {
                        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                            model.selectPlans()
                        }
                    }
                }

                filterChip(
                    title: String(localized: "Saved"),
                    symbol: "bookmark.fill",
                    count: model.savedMessages.count,
                    selected: model.showingSaved,
                    id: "saved"
                ) {
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                        model.selectSaved()
                    }
                }

                ForEach(model.visibleBuckets, id: \.self) { bucket in
                    filterChip(
                        title: bucket.chipTitle,
                        symbol: bucket.symbolName,
                        count: model.counts[bucket],
                        selected: !model.showingSaved && !model.showingPlans && model.selectedBucket == bucket,
                        id: bucket.rawValue
                    ) {
                        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                            model.selectBucket(bucket)
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
        }
        .accessibilityIdentifier("drawer-category-chips")
    }

    private func filterChip(
        title: String,
        symbol: String?,
        count: Int,
        selected: Bool,
        id: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 5) {
                if let symbol {
                    Image(systemName: symbol)
                        .font(.caption.weight(.semibold))
                }
                Text(verbatim: title)
                    .font(.caption.weight(.semibold))
                if count > 0 {
                    Text(count, format: .number)
                        .font(.caption2.weight(.semibold))
                        .monospacedDigit()
                        .opacity(selected ? 0.9 : 0.72)
                }
            }
            .foregroundStyle(selected ? VipiDesign.onHighlight : VipiDesign.ink)
            .padding(.horizontal, 12)
            .frame(minHeight: 36)
            .background(selected ? VipiDesign.accent : VipiDesign.surface, in: Capsule())
            .overlay(Capsule().strokeBorder(selected ? Color.clear : VipiDesign.bubbleBorder, lineWidth: 0.75))
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? [.isSelected] : [])
        .accessibilityIdentifier("drawer-chip-\(id)")
    }

    private func photoGrid(_ items: [DrawerIndexEntry]) -> some View {
        let columns = Array(repeating: GridItem(.flexible(), spacing: 4), count: 3)
        return LazyVGrid(columns: columns, spacing: 4) {
            ForEach(items) { entry in
                DrawerPhotoGridTile(
                    entry: entry,
                    vault: vault,
                    ref: ref,
                    onOpen: { openPhotoEntry(entry) },
                    onJumpToChat: { onJumpToMessage(entry.messageID, entry.timestampMs) }
                )
                .onAppear { model.loadMoreIfNeeded(for: entry) }
            }
        }
    }

    private func entriesList(_ items: [DrawerIndexEntry]) -> some View {
        ForEach(items) { entry in
            Group {
                switch entry.bucket {
                case .photos:
                    DrawerPhotoListCard(
                        entry: entry,
                        vault: vault,
                        ref: ref,
                        senderName: senderName(entry),
                        onOpen: { openPhotoEntry(entry) },
                        onJumpToChat: { onJumpToMessage(entry.messageID, entry.timestampMs) }
                    )
                case .voice:
                    DrawerVoiceCard(
                        entry: entry,
                        vault: vault,
                        senderName: senderName(entry),
                        canPlay: canOpenAttachment && openMedia != nil,
                        onPlay: { openMediaEntry(entry) },
                        onJumpToChat: { onJumpToMessage(entry.messageID, entry.timestampMs) }
                    )
                case .files:
                    DrawerFileCard(
                        entry: entry,
                        senderName: senderName(entry),
                        canOpen: canOpenAttachment && openMedia != nil,
                        onOpen: { openFileEntry(entry) },
                        onJumpToChat: { onJumpToMessage(entry.messageID, entry.timestampMs) }
                    )
                default:
                    DrawerServiceCard(
                        entry: entry,
                        senderName: senderName(entry),
                        onOpen: { openEntry(entry) },
                        onJumpToChat: { onJumpToMessage(entry.messageID, entry.timestampMs) }
                    )
                }
            }
            .onAppear { model.loadMoreIfNeeded(for: entry) }
        }
    }

    private var emptyState: some View {
        VStack(spacing: 10) {
            Image(systemName: model.isSearching ? "magnifyingglass" : "square.grid.2x2")
                .font(.title2)
                .foregroundStyle(VipiDesign.secondary)
            if model.isSearching {
                Text("No matches for “\(model.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines))”")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .multilineTextAlignment(.center)
                Text("Try a site name, artist, subreddit, place, or word from a message.")
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .multilineTextAlignment(.center)
            } else {
                Text("Nothing shared here yet")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Text(
                    isGroup
                        ? String(localized: "Links shared in this group are organized privately on your device.")
                        : String(
                            localized:
                                "Links, photos, videos, and voice notes shared in this chat are organized privately on your device."
                        )
                )
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .multilineTextAlignment(.center)
            }
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 48)
        .frame(maxWidth: .infinity)
    }

    private func openEntry(_ entry: DrawerIndexEntry) {
        if entry.isAttachment {
            switch entry.bucket {
            case .photos:
                openPhotoEntry(entry)
            case .files:
                openFileEntry(entry)
            default:
                openMediaEntry(entry)
            }
            return
        }
        guard let raw = entry.url, let url = URL(string: raw),
            SmartLinkClassifier.isValidPublicHttpsURL(raw)
        else { return }
        if entry.bucket.opensInImmersionBrowser, let openInImmersionBrowser {
            openInImmersionBrowser(url)
        } else {
            openURL(url)
        }
    }

    private func openPhotoEntry(_ entry: DrawerIndexEntry) {
        guard isTrusted, canOpenAttachment, loadPhoto != nil,
            let attachmentID = entry.attachmentID,
            let manifest = ChatMediaDrawerStore.attachmentManifest(
                vault, ref: ref, messageID: entry.messageID, attachmentID: attachmentID)
        else { return }
        activePhoto = DrawerAttachmentPresentation(id: entry.id, entry: entry, manifest: manifest)
    }

    private func openMediaEntry(_ entry: DrawerIndexEntry) {
        guard isTrusted, canOpenAttachment, openMedia != nil,
            let attachmentID = entry.attachmentID,
            let manifest = ChatMediaDrawerStore.attachmentManifest(
                vault, ref: ref, messageID: entry.messageID, attachmentID: attachmentID)
        else { return }
        activeMedia = DrawerAttachmentPresentation(id: entry.id, entry: entry, manifest: manifest)
    }

    private func openFileEntry(_ entry: DrawerIndexEntry) {
        guard isTrusted, canOpenAttachment, openMedia != nil,
            let attachmentID = entry.attachmentID,
            let manifest = ChatMediaDrawerStore.attachmentManifest(
                vault, ref: ref, messageID: entry.messageID, attachmentID: attachmentID)
        else { return }
        activeFile = DrawerAttachmentPresentation(id: entry.id, entry: entry, manifest: manifest)
    }
}
