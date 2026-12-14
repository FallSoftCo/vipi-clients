import Observation
import SwiftUI
import VipiCore

/// Presentation wrapper for opening an existing collaborative plan object by ID.
struct CollabPlanIDPresentation: Identifiable, Equatable {
    let id: String
}

/// Sheet mode for creating a new Decision pin or viewing/archiving an existing Decision.
enum DecisionSheetPresentation: Identifiable, Equatable {
    case create(prefillSummary: String, sourceMsgID: String?)
    case detail(decisionID: String)

    var id: String {
        switch self {
        case .create(_, let sourceID):
            return "create-\(sourceID ?? "new")"
        case .detail(let decisionID):
            return "detail-\(decisionID)"
        }
    }
}

/// Unified `@Observable` presentation router for Wave 6B-1 & 6B-2 collaborative sheets,
/// keeping `FriendConversationView.swift` and `GroupConversationView.swift` strictly under 700 LOC.
@MainActor @Observable final class CollabPlansSheetRouter {
    var showCallMeSheet = false
    var showTabSplitSheet = false
    var receiptSplitSeed: ReceiptParseResult? = nil
    var showNewTripSheet = false
    var activeTrip: CollabPlanIDPresentation? = nil
    var pendingPlaceForTrip: TripPlaceSuggestion? = nil
    var showNewChecklistSheet = false
    var activeChecklist: CollabPlanIDPresentation? = nil
    var showNewAvailabilitySheet = false
    var activeAvailability: CollabPlanIDPresentation? = nil
    var activeDecision: DecisionSheetPresentation? = nil
    var dismissedDecisionIDs: Set<String> = []

    func openTrip(_ tripID: String) {
        activeTrip = CollabPlanIDPresentation(id: tripID.lowercased())
    }

    func openChecklist(_ checklistID: String) {
        activeChecklist = CollabPlanIDPresentation(id: checklistID.lowercased())
    }

    func openAvailability(_ availabilityID: String) {
        activeAvailability = CollabPlanIDPresentation(id: availabilityID.lowercased())
    }

    func openDecision(_ decisionID: String) {
        activeDecision = .detail(decisionID: decisionID.lowercased())
    }

    func beginPinDecision(from text: String, messageID: UUID?) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let clipped = trimmed.count > 160 ? String(trimmed.prefix(160)) : trimmed
        activeDecision = .create(
            prefillSummary: clipped,
            sourceMsgID: messageID?.uuidString.lowercased()
        )
    }

    func openAddPlaceToTrip(_ suggestion: TripPlaceSuggestion) {
        pendingPlaceForTrip = suggestion
    }

    func dismissDecisionBanner(_ decisionID: String) {
        dismissedDecisionIDs.insert(decisionID.lowercased())
    }
}

/// Shared conversation context enabling Trip, Checklist, Availability, and Decision sheets
/// to operate identically in 1:1 chats, Group chats, and the `"Plans"` drawer surface.
@MainActor struct CollabConversationContext {
    let chat: ChatSession
    let groups: GroupsSession?
    let group: GroupSnapshot?
    let ref: ConversationRef
    let accountID: UUID
    let immersion: ConversationImmersion?
    let nameForID: (UUID) -> String
    let onRefresh: () -> Void
    let onToast: (String) -> Void
    let onJumpToMessage: ((UUID) -> Void)?

    var vault: MessageVault? {
        switch ref {
        case .direct:
            return chat.vault
        case .group:
            return groups?.store.vault ?? chat.vault
        }
    }

    var revision: Int {
        switch ref {
        case .direct:
            return chat.revision
        case .group:
            return groups?.revision ?? chat.revision
        }
    }

    var nowMs: Int64 { chat.now }

    func loadObject(_ objectID: String) -> VipiCollabObject? {
        _ = revision
        guard let vault else { return nil }
        return VipiCollabStore.load(vault, ref: ref, objectID: objectID)
    }

    func listObjects(kind: VipiCollabKind? = nil) -> [VipiCollabObject] {
        _ = revision
        guard let vault else { return [] }
        return VipiCollabStore.list(vault, ref: ref, kind: kind)
    }

    func activeTrips() -> [TripViewModel] {
        TripCollabCodec.activeTrips(from: listObjects(kind: .trip), nowMs: nowMs)
    }

    func activeDecisions() -> [DecisionViewModel] {
        DecisionCollabCodec.activeDecisions(from: listObjects(kind: .decision), nowMs: nowMs)
    }

    func actorName(_ actorKey: String) -> String {
        if actorKey.lowercased() == accountID.uuidString.lowercased() {
            return String(localized: "You")
        }
        guard let uuid = UUID(uuidString: actorKey) else {
            return String(localized: "Member")
        }
        return nameForID(uuid)
    }

    @discardableResult
    func sendCollab(text: String, payload: VipiCollabPayload, silent: Bool = false) async -> Bool {
        switch ref {
        case .direct(let peer):
            do {
                _ = try chat.send(text, peer: peer, silent: silent, collabObj: payload)
                onRefresh()
                Task { await chat.synchronize() }
                return true
            } catch {
                onToast(ChatSession.explanation(error))
                return false
            }
        case .group(let groupID):
            guard let groups, let activeGroup = group ?? groups.snapshot(groupID), groups.isActive(groupID) else {
                onToast(String(localized: "You’re no longer active in this group."))
                return false
            }
            let ok = await groups.send(
                activeGroup, text: text, collabObj: payload, silent: silent || payload.op == .patch
            )
            if ok {
                onRefresh()
            } else if let notice = groups.notice, !notice.isEmpty {
                onToast(notice)
            }
            return ok
        }
    }
}

/// Shared ViewModifier hosting all Wave 6B-2 collaborative plan sheets (Trip, Checklist,
/// Availability Finder, Decision Pin, and Quick `+ Add to Trip` Day Picker) for both 1:1 and Group chats.
struct CollabPlansSheetsModifier: ViewModifier {
    @Bindable var router: CollabPlansSheetRouter
    let context: CollabConversationContext?

    func body(content: Content) -> some View {
        content
            .sheet(isPresented: $router.showNewTripSheet) {
                if let context {
                    TripPlannerSheet(context: context, tripID: nil)
                }
            }
            .sheet(item: $router.activeTrip) { target in
                if let context {
                    TripPlannerSheet(context: context, tripID: target.id)
                }
            }
            .sheet(item: $router.pendingPlaceForTrip) { suggestion in
                if let context {
                    AddPlaceToTripSheet(context: context, suggestion: suggestion)
                }
            }
            .sheet(isPresented: $router.showNewChecklistSheet) {
                if let context {
                    SharedChecklistSheet(context: context, checklistID: nil)
                }
            }
            .sheet(item: $router.activeChecklist) { target in
                if let context {
                    SharedChecklistSheet(context: context, checklistID: target.id)
                }
            }
            .sheet(isPresented: $router.showNewAvailabilitySheet) {
                if let context {
                    AvailabilityFinderSheet(context: context, availabilityID: nil)
                }
            }
            .sheet(item: $router.activeAvailability) { target in
                if let context {
                    AvailabilityFinderSheet(context: context, availabilityID: target.id)
                }
            }
            .sheet(item: $router.activeDecision) { mode in
                if let context {
                    switch mode {
                    case .create(let prefillSummary, let sourceMsgID):
                        DecisionPinComposerSheet(
                            context: context,
                            prefillSummary: prefillSummary,
                            sourceMsgID: sourceMsgID
                        )
                    case .detail(let decisionID):
                        DecisionDetailSheet(context: context, decisionID: decisionID)
                    }
                }
            }
    }
}
