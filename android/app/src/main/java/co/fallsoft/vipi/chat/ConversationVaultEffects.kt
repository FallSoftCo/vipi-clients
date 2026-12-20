package co.fallsoft.vipi.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.media.VoicePlaybackResumeStore
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun rememberDeferredActionDraft(
    chat: ChatSession,
    peer: UUID,
    conversation: ConversationRef.Direct,
): MessageActionDraft {
    val draftActions =
        remember(chat.streakVault, conversation) {
            MessageActionDraft(chat.streakVault, conversation, loadImmediately = false)
        }
    LaunchedEffect(draftActions, chat.ioDispatcher) { draftActions.loadAsync(chat.ioDispatcher) }
    DisposableEffect(chat, peer) { onDispose { chat.flushCompose(peer) } }
    return draftActions
}

internal fun launchGuardedDirectSend(
    scope: CoroutineScope,
    inFlight: androidx.compose.runtime.MutableState<Boolean>,
    action: suspend () -> Unit,
) {
    if (inFlight.value) return
    inFlight.value = true
    scope.launch {
        try {
            action()
        } finally {
            inFlight.value = false
        }
    }
}

@Composable
internal fun rememberAutoLinksEnabled(vault: VaultStore?, revision: Int): Boolean {
    var enabled by remember(vault) { mutableStateOf(false) }
    LaunchedEffect(vault, revision) {
        enabled = if (vault == null) false else withContext(Dispatchers.IO) { vault.autoLinks() }
    }
    return enabled
}

@Composable
internal fun rememberGesturesGuideDismissed(
    vault: VaultStore?
): androidx.compose.runtime.MutableState<Boolean> {
    val state = remember(vault) { mutableStateOf(true) }
    LaunchedEffect(vault) {
        state.value =
            withContext(Dispatchers.IO) {
                if (vault == null) false else ChatGesturesGuideStore.isDismissed(vault)
            }
    }
    return state
}

@Composable
internal fun rememberSavedMessageIds(
    vault: VaultStore?,
    revision: Int,
    conversation: ConversationRef,
): Set<UUID> {
    var savedIds by remember(vault, conversation) { mutableStateOf<Set<UUID>>(emptySet()) }
    LaunchedEffect(vault, revision, conversation) {
        savedIds =
            if (vault == null) emptySet()
            else
                withContext(Dispatchers.IO) {
                    SavedMessageStore.savedMessageIds(vault, conversation)
                }
    }
    return savedIds
}

@Composable
internal fun rememberVisibleReactions(
    vault: VaultStore?,
    revision: Int,
    conversation: ConversationRef,
    messageId: UUID,
    sender: UUID,
): Map<UUID, String> {
    var reactions by
        remember(vault, conversation, messageId, sender) {
            mutableStateOf<Map<UUID, String>>(emptyMap())
        }
    LaunchedEffect(vault, revision, conversation, messageId, sender) {
        reactions =
            if (vault == null) emptyMap()
            else
                withContext(Dispatchers.IO) {
                    ConversationReactions(vault).visible(conversation, messageId, sender)
                }
    }
    return reactions
}

@Composable
internal fun rememberDirectQuoteTarget(
    chat: ChatSession,
    peer: UUID,
    quote: MessageQuote?,
): ChatItem? {
    var original by remember(peer, quote) { mutableStateOf<ChatItem?>(null) }
    LaunchedEffect(chat, chat.revision, peer, quote) {
        original =
            if (quote == null) null
            else
                withContext(chat.ioDispatcher) {
                    chat.quoteTarget(peer, quote.message, quote.sender)
                }
    }
    return original
}

@Composable
internal fun rememberVoiceResumeMs(
    vault: VaultStore?,
    attachmentId: UUID,
    durationMs: Long,
): Long {
    var resumeMs by remember(vault, attachmentId) { mutableLongStateOf(0L) }
    LaunchedEffect(vault, attachmentId, durationMs) {
        resumeMs =
            if (vault == null) 0L
            else
                withContext(Dispatchers.IO) {
                    runCatching {
                            VoicePlaybackResumeStore.readPosition(
                                vault,
                                attachmentId.toString(),
                                durationMs,
                            )
                        }
                        .getOrDefault(0L)
                }
    }
    return resumeMs
}

@Composable
internal fun rememberGesturesWithCornerHints(
    key1: Any?,
    key2: Any?,
    key3: Any?,
    vaultProvider: () -> VaultStore?,
    vaultKey: VaultStore?,
    mode: ImmersionMode,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): FullMessageGestures {
    val gestures =
        remember(key1, key2, key3) {
            FullMessageGestures().also {
                it.mode = mode
                it.actions.onOverlayOpened = {
                    val vault = vaultProvider()
                    scope.launch {
                        val updated =
                            withContext(ioDispatcher) { ReactionCornerHintStore.recordOpen(vault) }
                        it.actions.reactionCornerOpens = updated
                    }
                }
            }
        }
    LaunchedEffect(gestures, vaultKey) {
        val vault = vaultKey
        gestures.actions.reactionCornerOpens =
            withContext(ioDispatcher) { ReactionCornerHintStore.openCount(vault) }
    }
    return gestures
}
