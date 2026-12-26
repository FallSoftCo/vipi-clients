import SwiftUI
import VipiCore

/// Ownership: Cohesive `@MainActor @Observable` UI state backing `GroupConversationView`,
/// collapsing 61 individual `@State` wrappers (43 non-private) into one encapsulated view-owned reference.
/// Threading: `@MainActor`-isolated. Imperative handles (`Task`, observers, debouncers,
/// refresh generation box) are `@ObservationIgnored` so they never trigger spurious SwiftUI redraws.
@MainActor @Observable final class GroupConversationUIState {
    // MARK: - Owned Controllers
    var immersion: ConversationImmersion
    let speech = SpeechPlayback(autoDownloadNeuralVoice: true)
    let autoplay = ChatAutoplay()
    let overlayRegistry = MessageOverlayRegistry()
    let downloadCoordinator = LanguageSwitchDownloadCoordinator()
    let keyboardObserver = KeyboardVisibilityObserver()
    let collab = CollabPlansSheetRouter()
    let composerLens = LiveComposerLensController()
    let voiceNotePlayback = VoiceNotePlaybackController()
    let voiceAutoAdvance = VoiceNoteAutoAdvanceCoordinator()
    let voice = InlineVoiceComposer()
    @ObservationIgnored let groupRefreshBox = GroupRefreshGenerationBox()

    // MARK: - Timeline & Snapshots
    var loadedMessages: [GroupMessage] = []
    var historyPagination = GroupHistoryPagination()
    var groupReactionsSnapshot: [UUID: [MessageReactions.Entry]] = [:]
    var groupActiveDecisionsSnapshot: [DecisionViewModel] = []
    var groupActiveTripsSnapshot: [TripViewModel] = []
    var heldMessagesSnapshot: [GroupIncoming] = []
    var visibleMessages = Set<UUID>()
    var unseenIncoming = Set<UUID>()
    var savedMessageIDs: Set<UUID> = []
    var unreadDigest: UnreadDigest?
    var didCaptureUnreadDigest = false
    var highlightedMessage: UUID?
    var animateMessageInsertions = false
    var autoRequestedPairs: Set<TranslationPair> = []

    // MARK: - Composer & Actions
    var text = ""
    var composing = false
    var draftLoaded = false
    var rejectedDraftEdit = false
    var sendQuietlyArmed = false
    var error: String?
    var cameraNotice: (message: String, showSettings: Bool)?
    var isSubmittingSend = false
    var sendFeedbackCount = 0
    var actionDraft = MessageActionDraft()
    var selectedActions: UUID?
    var footerMode: ConversationFooterMode = .chat
    var jumpBack = JumpBackStack()

    // MARK: - Overlays, Sheets & Menus
    var showInfo = false
    var showSearch = false
    var showEtiquetteSheet = false
    var openSearchAfterInfoDismiss = false
    var voiceHelp = false
    var showGesturesGuide = false
    var gesturesGuideDismissed = false
    var reactionCornerRetired = false
    var translationHelp: TranslationPair?
    var reporting: HumanReportSelection?
    var blockingMember: GroupMemberBlockTarget?
    var blockBusy = false
    var dismissAfterBlock = false
    var notificationPrompt: NotificationPromptCoordinator.ConversationPrompt?
    var restoreNotificationFocus = false

    // MARK: - Notices & Toasts
    var qolToast: QoLToastState?

    // MARK: - Scroll & Navigation
    var followingLatest = true
    var scrolling = false
    var userScrolling = false
    var scrollToLatestRevision = 0
    var conversationActive = false
    var pendingDrawerJumpID: UUID?
    var activeDrawerJumpID: UUID?
    var headerViewport: CGFloat = 0

    // MARK: - Imperative Handles (Non-Observed)
    @ObservationIgnored var arrivalObserver: UUID?
    @ObservationIgnored var notificationTask: Task<Void, Never>?
    @ObservationIgnored var foregroundResumeTask: Task<Void, Never>?
    @ObservationIgnored var drawerJumpTask: Task<Void, Never>?
    @ObservationIgnored var qolToastTask: Task<Void, Never>?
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
