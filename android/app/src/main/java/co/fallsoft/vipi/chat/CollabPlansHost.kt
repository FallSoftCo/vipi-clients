package co.fallsoft.vipi.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope

/** Target message metadata for prefilling `"Pin as Decision"` from long-press quick actions. */
internal data class PinDecisionTarget(
    val sourceMsgId: String?,
    val prefillSummary: String,
)

/** Shared ephemeral sheet/modal state for Wave 6B-2 Plans across 1:1 and Group conversations. */
internal class CollabPlanSheetState {
    var showCreateTrip by mutableStateOf(false)
    var openTripId by mutableStateOf<String?>(null)
    var quickAddPlaceDraft by mutableStateOf<TripStopDraft?>(null)
    var showCreateChecklist by mutableStateOf(false)
    var openChecklistId by mutableStateOf<String?>(null)
    var showCreateAvailability by mutableStateOf(false)
    var openAvailabilityId by mutableStateOf<String?>(null)
    var pinDecisionTarget by mutableStateOf<PinDecisionTarget?>(null)
    var openDecisionId by mutableStateOf<String?>(null)
    var openTabSplitId by mutableStateOf<String?>(null)
    var dismissedDecisionIds by mutableStateOf<Set<String>>(emptySet())

    val anyOpen: Boolean
        get() =
            showCreateTrip ||
                openTripId != null ||
                quickAddPlaceDraft != null ||
                showCreateChecklist ||
                openChecklistId != null ||
                showCreateAvailability ||
                openAvailabilityId != null ||
                pinDecisionTarget != null ||
                openDecisionId != null ||
                openTabSplitId != null

    fun openExisting(obj: CollabWireObject) {
        when (obj.kind) {
            CollabKind.TRIP -> openTripId = obj.id
            CollabKind.CHECKLIST -> openChecklistId = obj.id
            CollabKind.AVAILABILITY -> openAvailabilityId = obj.id
            CollabKind.DECISION -> openDecisionId = obj.id
            CollabKind.TAB_SPLIT -> openTabSplitId = obj.id
        }
    }

    fun dismissDecisionBanner(decisionId: String) {
        dismissedDecisionIds = dismissedDecisionIds + decisionId
    }
}

/**
 * Unified 1:1 & Group E2EE dispatcher for Wave 6B-2 `collab_obj` plans (`trip`, `checklist`,
 * `availability`, `decision`) with zero new transport protocols and clean plain-text fallbacks.
 */
internal object CollabPlanDispatcher {
    suspend fun sendCollab(
        chat: ChatSession,
        ref: ConversationRef,
        obj: CollabWireObject,
        fallbackText: String,
        silent: Boolean,
        groupsSession: GroupsSession? = null,
        group: GroupSnapshot? = null,
        onError: (String) -> Unit = {},
    ): Boolean {
        val safeFallback = fallbackText.trim().ifBlank { obj.title.ifBlank { "Plan update" } }
        return try {
            when (ref) {
                is ConversationRef.Direct -> {
                    chat.sendWithFeatures(
                        text = safeFallback,
                        peer = ref.peer,
                        features = ChatFeatures(collabObj = obj),
                        silent = silent,
                    )
                    chat.bumpRevision()
                    chat.synchronize()
                    true
                }
                is ConversationRef.Group -> {
                    val gs = groupsSession ?: chat.groups
                    val snap = group ?: gs?.group(ref.groupID)
                    if (gs == null || snap == null) return false
                    val sent =
                        gs.send(
                            group = snap,
                            text = safeFallback,
                            features = ChatFeatures(collabObj = obj),
                            silent = silent,
                        )
                    if (sent) {
                        gs.revision++
                        chat.bumpRevision()
                    }
                    sent
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            onError(ChatSession.explanation(chat.appContext, error))
            false
        }
    }
}

/**
 * Unified overlay host mounting all Wave 6B-2 interactive sheets and dialogs for both 1:1 and Group
 * conversations.
 */
@Composable
internal fun CollabPlansOverlaysHost(
    chat: ChatSession,
    vault: VaultStore?,
    ref: ConversationRef,
    plans: CollabPlanSheetState,
    author: (UUID) -> String,
    translation: ConversationTranslation?,
    scope: CoroutineScope,
    groupsSession: GroupsSession? = null,
    group: GroupSnapshot? = null,
    onJumpToMessage: ((UUID) -> Unit)? = null,
    onMutated: () -> Unit = {},
    onError: (String) -> Unit = {},
) {
    val activeVault = vault ?: chat.streakVault ?: return
    val selfId = chat.profile?.id ?: groupsSession?.account ?: return
    val revision = chat.revision + (groupsSession?.revision ?: 0)

    if (plans.showCreateTrip || plans.openTripId != null) {
        TripPlannerSheet(
            chat = chat,
            vault = activeVault,
            ref = ref,
            selfId = selfId,
            tripId = plans.openTripId,
            revision = revision,
            translation = translation,
            scope = scope,
            groupsSession = groupsSession,
            group = group,
            onMutated = onMutated,
            onError = onError,
            onDismiss = {
                plans.showCreateTrip = false
                plans.openTripId = null
            },
        )
    }

    plans.quickAddPlaceDraft?.let { placeDraft ->
        QuickAddPlaceToTripSheet(
            chat = chat,
            vault = activeVault,
            ref = ref,
            selfId = selfId,
            draft = placeDraft,
            revision = revision,
            scope = scope,
            groupsSession = groupsSession,
            group = group,
            onAdded = { tripId ->
                plans.quickAddPlaceDraft = null
                onMutated()
                plans.openTripId = tripId
            },
            onError = onError,
            onDismiss = { plans.quickAddPlaceDraft = null },
        )
    }

    if (plans.showCreateChecklist || plans.openChecklistId != null) {
        SharedChecklistSheet(
            chat = chat,
            vault = activeVault,
            ref = ref,
            selfId = selfId,
            checklistId = plans.openChecklistId,
            revision = revision,
            author = author,
            scope = scope,
            groupsSession = groupsSession,
            group = group,
            onMutated = onMutated,
            onError = onError,
            onDismiss = {
                plans.showCreateChecklist = false
                plans.openChecklistId = null
            },
        )
    }

    if (plans.showCreateAvailability || plans.openAvailabilityId != null) {
        AvailabilityFinderSheet(
            chat = chat,
            vault = activeVault,
            ref = ref,
            selfId = selfId,
            availabilityId = plans.openAvailabilityId,
            revision = revision,
            author = author,
            scope = scope,
            groupsSession = groupsSession,
            group = group,
            onMutated = onMutated,
            onError = onError,
            onDismiss = {
                plans.showCreateAvailability = false
                plans.openAvailabilityId = null
            },
        )
    }

    plans.pinDecisionTarget?.let { target ->
        PinDecisionDialog(
            chat = chat,
            ref = ref,
            selfId = selfId,
            target = target,
            scope = scope,
            groupsSession = groupsSession,
            group = group,
            onPinned = {
                plans.pinDecisionTarget = null
                onMutated()
            },
            onError = onError,
            onDismiss = { plans.pinDecisionTarget = null },
        )
    }

    plans.openDecisionId?.let { decisionId ->
        DecisionDetailSheet(
            chat = chat,
            vault = activeVault,
            ref = ref,
            selfId = selfId,
            decisionId = decisionId,
            revision = revision,
            scope = scope,
            groupsSession = groupsSession,
            group = group,
            onJumpToMessage = onJumpToMessage,
            onMutated = onMutated,
            onError = onError,
            onDismiss = { plans.openDecisionId = null },
        )
    }

    plans.openTabSplitId?.let { splitId ->
        PlanTabSplitDetailSheet(
            chat = chat,
            vault = activeVault,
            ref = ref,
            splitId = splitId,
            revision = revision,
            author = author,
            scope = scope,
            groupsSession = groupsSession,
            group = group,
            onDismiss = { plans.openTabSplitId = null },
        )
    }
}
