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
    let walkieAutoplay = WalkieAutoplayDeduplicator()
    let voice = InlineVoiceComposer()
    let deepStuckTracker = DeepImmersionStuckTracker()
    var immersionToggleFrame: CGRect = .zero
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
    var voiceCaptionTexts: [String: String] = [:]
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
    var isGroupWalkieExpanded = false
    var isGroupWalkiePullUpRecording = false
    var groupWalkieCancelSignal = 0
    var activeWalkieSpeakerName: String?
    var walkieAutoplaySeeded = false
    var dismissedNeuralVoiceLanguages: Set<String> = []
    var horizonCollapseSignal = 0
    var topSafeAreaInset: CGFloat? = nil
    var showSearch = false
    var showEtiquetteSheet = false
    var openSearchAfterInfoDismiss = false
    var voiceHelp = false
    var userRequestedVoiceAction = false
    var showGroupStatusSheet = false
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
    var isScrollInteracting = false
    var currentOverscrollPastBottomPt: CGFloat = 0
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
    @ObservationIgnored var walkiePullUpHoldTask: Task<Void, Never>?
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

    func cancelGroupWalkiePullUpHold(resetActiveRecording: Bool = true) {
        walkiePullUpHoldTask?.cancel()
        walkiePullUpHoldTask = nil
        if currentOverscrollPastBottomPt != 0 {
            currentOverscrollPastBottomPt = 0
        }
        if resetActiveRecording && isGroupWalkiePullUpRecording {
            isGroupWalkiePullUpRecording = false
        }
    }

    func evaluateWalkiePullUpHold(
        overscrollPastBottomPt: CGFloat,
        eligible: Bool,
        onActivate: @escaping @MainActor () -> Void
    ) {
        let clampedOverscroll =
            overscrollPastBottomPt.isFinite ? max(0, overscrollPastBottomPt) : 0
        if abs(currentOverscrollPastBottomPt - clampedOverscroll) > 0.25 {
            currentOverscrollPastBottomPt = clampedOverscroll
        }
        guard eligible, isScrollInteracting, !isGroupWalkiePullUpRecording, !isGroupWalkieExpanded else {
            if !isGroupWalkiePullUpRecording {
                cancelGroupWalkiePullUpHold(resetActiveRecording: false)
            }
            return
        }
        guard clampedOverscroll >= GroupWalkieInlinePolicy.pullUpHoldThresholdPt else {
            walkiePullUpHoldTask?.cancel()
            walkiePullUpHoldTask = nil
            return
        }
        guard walkiePullUpHoldTask == nil else { return }
        let holdStart = Date()
        walkiePullUpHoldTask = Task { @MainActor [weak self] in
            let dwellMs = Int((GroupWalkieInlinePolicy.pullUpHoldDwellSeconds * 1_000).rounded())
            try? await Task.sleep(for: .milliseconds(dwellMs))
            guard !Task.isCancelled, let self else { return }
            self.walkiePullUpHoldTask = nil
            let elapsed = Date().timeIntervalSince(holdStart)
            guard
                GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                    pullPastBottomPt: self.currentOverscrollPastBottomPt,
                    holdDurationSeconds: elapsed,
                    isFingerHeld: self.isScrollInteracting,
                    isAlreadyRecording: self.isGroupWalkieExpanded || self.isGroupWalkiePullUpRecording
                )
            else { return }
            onActivate()
            self.isGroupWalkiePullUpRecording = true
        }
    }
}

struct GroupScrollGeometry: Equatable {
    let visibleHeight: CGFloat
    let contentHeight: CGFloat
    let bottomInset: CGFloat
    let remaining: CGFloat
    let overscrollPastBottom: CGFloat

    init(_ geometry: ScrollGeometry) {
        visibleHeight = geometry.visibleRect.height
        contentHeight = geometry.contentSize.height
        bottomInset = geometry.contentInsets.bottom
        remaining = contentHeight + bottomInset - geometry.contentOffset.y - visibleHeight
        let maxOffsetY = max(0, contentHeight + bottomInset - visibleHeight)
        overscrollPastBottom = max(0, geometry.contentOffset.y - maxOffsetY)
    }

    func didResize(from old: GroupScrollGeometry) -> Bool {
        abs(old.visibleHeight - visibleHeight) > 0.5
            || abs(old.contentHeight - contentHeight) > 0.5
            || abs(old.bottomInset - bottomInset) > 0.5
    }
}
