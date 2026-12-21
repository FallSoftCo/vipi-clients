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
    let composerLens = LiveComposerLensController()
    @ObservationIgnored let timelineGeometry = DirectTimelineGeometryBox()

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
    var showGesturesGuide = false
    var gesturesGuideDismissed = false
    var showLanguageBridge = false
    var showMediaDrawer = false
    var showSearch = false
    var reactionCornerRetired = false
    var translationHelpPair: TranslationPair?
    var showMessageStatus = false
    var reporting: HumanReportSelection?
    var choosingReport = false
    var chosenReportMessage: ChatItem?
    var activePhoto: FriendConversationView.ActiveDirectPhoto?
    var notificationPrompt: NotificationPromptCoordinator.ConversationPrompt?
    var restoreNotificationFocus = false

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
    var position = ScrollPosition(idType: UUID.self, edge: .bottom)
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
}
