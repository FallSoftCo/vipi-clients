import SwiftUI
import VipiCore

/// Ownership: Cohesive `@MainActor @Observable` UI state backing `FriendConversationView`,
/// collapsing 83 individual `@State` wrappers (80 non-private) into one encapsulated view-owned reference.
/// Threading: `@MainActor`-isolated. Imperative handles (`Task`, observers, debouncers,
/// geometry box) are `@ObservationIgnored` so they never trigger spurious SwiftUI redraws.
@MainActor @Observable final class FriendConversationUIState {
    // MARK: - Owned Controllers
    var immersion: ConversationImmersion
    let speech = SpeechPlayback(autoDownloadNeuralVoice: true)
    let voice = InlineVoiceComposer()
    let autoplay = ChatAutoplay()
    let overlayRegistry = MessageOverlayRegistry()
    let downloadCoordinator = LanguageSwitchDownloadCoordinator()
    let keyboardObserver = KeyboardVisibilityObserver()
    let collab = CollabPlansSheetRouter()
    let voiceAutoAdvance = VoiceNoteAutoAdvanceCoordinator()
    let voiceNotePlayback = VoiceNotePlaybackController()
    let walkieAutoplay = WalkieAutoplayDeduplicator()
    let composerLens = LiveComposerLensController()
    let deepStuckTracker = DeepImmersionStuckTracker()
    var immersionToggleFrame: CGRect = .zero
    @ObservationIgnored let timelineGeometry = DirectTimelineGeometryBox()
    @ObservationIgnored let scrollController = DirectScrollPositionController()
    @ObservationIgnored let directGrammarCache = DirectGrammarResolutionCache()

    // MARK: - Timeline & Snapshots
    var messages: [ChatItem] = []
    var reactionsSnapshot: [UUID: [MessageReactions.Entry]] = [:]
    var quotedOriginalsSnapshot: [UUID: ChatItem] = [:]
    var activeDecisionsSnapshot: [DecisionViewModel] = []
    var activeCallMeSnapshot: CallMeActiveRecord? = nil
    var supportsReactions = false
    var earlierAvailable = false
    var loaded = false
    var animateMessageInsertions = false
    var unreadDigest: UnreadDigest?
    var savedMessageIDs: Set<UUID> = []
    var voiceCaptionTexts: [String: String] = [:]
    var walkieAutoplaySeeded = false
    var unseenIncoming = Set<UUID>()
    var highlightedMessage: UUID?
    var autoRequestedPairs: Set<TranslationPair> = []

    // MARK: - Composer & Actions
    var text = ""
    var composing = false
    var rejectedDraftEdit = false
    var sendQuietlyArmed = false
    var actionDraft = MessageActionDraft()
    var selectedActions: UUID?
    var copyOriginal = CopyOriginalContext(editorID: "message-input")
    var footerMode: ConversationFooterMode = .chat
    var jumpBack = JumpBackStack()

    // MARK: - Overlays, Sheets & Menus
    var confirmBlock = false
    var confirmDeleteChat = false
    var confirmDeleteRequest = false
    var confirmBlockRequest = false
    var dismissAfterBlockRequest = false
    var blockBusy = false
    var showSecurityNumber = false
    var showVoiceHelp = false
    var showTranslationHelp = false
    var showContactProfile = false
    var showLanguageBridge = false
    var showMediaDrawer = false
    var showSearch = false
    var showEtiquetteSheet = false
    var showCustomSoundSheet = false
    var reactionCornerRetired = false
    var translationHelpPair: TranslationPair?
    var showMessageStatus = false
    var userRequestedVoiceAction = false
    var dismissedNeuralVoiceLanguages: Set<String> = []
    var horizonCollapseSignal = 0
    var topSafeAreaInset: CGFloat? = nil
    var reporting: HumanReportSelection?
    var choosingReport = false
    var chosenReportMessage: ChatItem?
    var activePhoto: FriendConversationView.ActiveDirectPhoto?
    var notificationPrompt: NotificationPromptCoordinator.ConversationPrompt?
    var restoreNotificationFocus = false
    var showGuestClaimSheet = false
    var guestClaimClearLoginHint = false

    func openGuestClaimSheet(clearLoginHint: Bool = false) {
        guestClaimClearLoginHint = clearLoginHint
        showGuestClaimSheet = true
    }

    // MARK: - Notices & Toasts
    var error: String?
    var cameraNotice: (message: String, showSettings: Bool)?
    var qolToast: QoLToastState?

    // MARK: - Scroll & Anchors
    var followingLatest = true
    var conversationActive = false
    var canAnchorBottomResize = false
    var scrolling = false
    var userScrolling = false
    var jumpRevision = 0
    var modeAnchor: FriendConversationView.ModeReadingAnchor?
    var pageAnchorID: UUID?
    var textSizeAnchorID: UUID?
    var headerViewport: CGFloat = 0

    // MARK: - Imperative Handles (Non-Observed)
    @ObservationIgnored var messageObserver: UUID?
    @ObservationIgnored var quoteJump: Task<Void, Never>?
    @ObservationIgnored var qolToastTask: Task<Void, Never>?
    @ObservationIgnored var notificationTask: Task<Void, Never>?
    @ObservationIgnored var foregroundResumeTask: Task<Void, Never>?
    @ObservationIgnored var modeAnchorTask: Task<Void, Never>?
    @ObservationIgnored var pageRestore: Task<Void, Never>?
    @ObservationIgnored var viewportRestore: Task<Void, Never>?
    @ObservationIgnored var readingRestore: Task<Void, Never>?
    @ObservationIgnored var textSizeRestore: Task<Void, Never>?
    @ObservationIgnored var draftDebouncer: DraftPersistenceDebouncer?

    init(immersion: ConversationImmersion) {
        self.immersion = immersion
    }

    func bindDownloadCompletion() {
        downloadCoordinator.onCompleted = { [weak self] in
            guard let immersion = self?.immersion else { return }
            Task { await immersion.refreshAvailability() }
        }
    }
}

/// Bridges imperative `ScrollPosition` commands from `FriendConversationView` helpers to a leaf
/// `@State private var position` owned by `DirectScrollPositionModifier` so SwiftUI's scroll
/// feedback never writes into `@Observable` and never invalidates `ConversationPagedModesContainer`.
@MainActor final class DirectScrollPositionController {
    private var activeToken: UUID?
    private var scrollToIDHandler: ((UUID, UnitPoint?) -> Void)?
    private var scrollToPointHandler: ((CGFloat, CGFloat) -> Void)?

    func bind(
        token: UUID,
        scrollToID: @escaping (UUID, UnitPoint?) -> Void,
        scrollToPoint: @escaping (CGFloat, CGFloat) -> Void
    ) {
        activeToken = token
        scrollToIDHandler = scrollToID
        scrollToPointHandler = scrollToPoint
    }

    func unbind(token: UUID) {
        guard activeToken == token else { return }
        activeToken = nil
        scrollToIDHandler = nil
        scrollToPointHandler = nil
    }

    func scrollTo(id: UUID, anchor: UnitPoint? = nil) {
        scrollToIDHandler?(id, anchor)
    }

    func scrollTo(x: CGFloat, y: CGFloat) {
        scrollToPointHandler?(x, y)
    }
}

struct DirectScrollPositionModifier: ViewModifier {
    let controller: DirectScrollPositionController
    @State private var position = ScrollPosition(idType: UUID.self, edge: .bottom)
    @State private var bindToken = UUID()

    func body(content: Content) -> some View {
        content
            .scrollPosition($position)
            .onAppear { bind() }
            .onChange(of: ObjectIdentifier(controller)) { _, _ in bind() }
            .onDisappear { controller.unbind(token: bindToken) }
    }

    private func bind() {
        let binding = $position
        controller.bind(
            token: bindToken,
            scrollToID: { id, anchor in
                binding.wrappedValue.scrollTo(id: id, anchor: anchor)
            },
            scrollToPoint: { x, y in
                binding.wrappedValue.scrollTo(x: x, y: y)
            }
        )
    }
}

/// Per-message `@MainActor` memoization cache for `FriendConversationView.resolvedDirectGrammar(_:)`
/// so scrolling 100+ messages in `ForEach` does not re-run `GrammarLanguageDetector.resolveTarget`
/// on every SwiftUI `body` pass.
@MainActor final class DirectGrammarResolutionCache {
    private struct Entry {
        let rawText: String
        let cachedPracticeText: String?
        let cachedPracticeLanguage: String?
        let cachedInputLanguage: String?
        let targetLanguage: String
        let knownLanguage: String
        let result: (text: String, language: GrammarLanguage)?
    }

    private static let maxEntries = 512
    private var entries: [UUID: Entry] = [:]
    private var insertionOrder: [UUID] = []
    private(set) var computeCountForTesting = 0

    func resolve(
        messageID: UUID,
        rawText: String,
        cachedPracticeText: String?,
        cachedPracticeLanguage: String?,
        cachedInputLanguage: String?,
        targetLanguage: String,
        knownLanguage: String,
        compute: () -> (text: String, language: GrammarLanguage)?
    ) -> (text: String, language: GrammarLanguage)? {
        if let existing = entries[messageID],
            existing.targetLanguage == targetLanguage,
            existing.knownLanguage == knownLanguage,
            existing.cachedPracticeLanguage == cachedPracticeLanguage,
            existing.cachedInputLanguage == cachedInputLanguage,
            existing.rawText == rawText,
            existing.cachedPracticeText == cachedPracticeText
        {
            return existing.result
        }
        let resolved = compute()
        computeCountForTesting += 1
        if entries[messageID] == nil {
            if entries.count >= Self.maxEntries, let evicted = insertionOrder.first {
                insertionOrder.removeFirst()
                entries.removeValue(forKey: evicted)
            }
            insertionOrder.append(messageID)
        }
        entries[messageID] = Entry(
            rawText: rawText,
            cachedPracticeText: cachedPracticeText,
            cachedPracticeLanguage: cachedPracticeLanguage,
            cachedInputLanguage: cachedInputLanguage,
            targetLanguage: targetLanguage,
            knownLanguage: knownLanguage,
            result: resolved
        )
        return resolved
    }
}
