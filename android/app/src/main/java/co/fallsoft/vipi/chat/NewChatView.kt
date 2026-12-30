package co.fallsoft.vipi.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.InviteFriendButton
import co.fallsoft.vipi.app.TopBar
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.auth.PhoneContactInvitations
import co.fallsoft.vipi.ui.ScreenSpot
import co.fallsoft.vipi.ui.VipiBrandText
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiAnimateItem
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class SavedFriend(val id: UUID, val name: String, val username: String?)

@Composable
private fun GuestNewChatNotice(model: VipiModel) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TopBar(model)
            Text(
                stringResource(R.string.guest_text_only_notice),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { model.showGuestClaimSheet = true },
                modifier =
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("new-chat-guest-claim"),
            ) {
                Text(stringResource(R.string.guest_save_account_short))
            }
        }
    }
}

@Composable
internal fun NewChatView(model: VipiModel) {
    if (model.authentication.isGuest) {
        GuestNewChatNotice(model)
        return
    }
    NewChatActiveView(model)
}

private suspend fun performNewChatLookup(
    context: android.content.Context,
    active: ChatSession,
    exact: String,
    current: () -> Boolean,
    open: (UUID) -> Unit,
    onError: (String) -> Unit,
    onDone: () -> Unit,
) {
    try {
        val result = active.find(exact)
        if (current() && result.id in active.blockedPeers)
            onError(context.getString(R.string.new_chat_unavailable))
        else open(result.id)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        if (current()) onError(ChatSession.explanation(context, failure))
    } finally {
        onDone()
    }
}

@Composable
private fun NewChatInviteFooter(model: VipiModel, onOpenContacts: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            InviteFriendButton(model)
            TextButton(onClick = onOpenContacts) {
                Text(stringResource(R.string.new_chat_phone_contacts))
            }
        }
        Text(
            stringResource(R.string.new_chat_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NewChatGroupsActions(
    chat: ChatSession,
    current: () -> Boolean,
    openGroups: (Boolean) -> Unit,
) {
    Column {
        NewGroupAction { if (current()) openGroups(true) }
        if (chat.groups?.remoteAvailable == true)
            TextButton(
                onClick = { if (current()) openGroups(false) },
                modifier = Modifier.testTag("open-groups"),
            ) {
                Text(stringResource(R.string.groups_and_invitations))
            }
    }
}

@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.SavedFriendRow(
    friend: SavedFriend,
    motionEnabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        vipiAnimateItem(motionEnabled, Modifier.fillMaxWidth())
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("saved-friend-${friend.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ContactAvatar(friend.name, friend.id)
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(friend.name, style = MaterialTheme.typography.bodyLarge)
            friend.username?.let {
                Text(
                    "@$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NewChatActiveView(model: VipiModel) {
    val chat =
        model.chat?.takeIf {
            it.userID == model.authentication.userID && it.ready && !it.needsReauthentication
        }
    key(chat, model.invitationUsername) {
        val context = LocalContext.current
        val view = LocalView.current
        val motionEnabled = rememberVipiMotionEnabled()
        val keyboard = LocalSoftwareKeyboardController.current
        val scope = rememberCoroutineScope()
        var query by remember { mutableStateOf(model.initialFriendQuery(chat)) }
        var editing by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(error) { if (error != null) VipiHaptics.actionReject(view) }
        var contactsOpen by remember { mutableStateOf(false) }
        val friends =
            remember(chat, chat?.contacts, chat?.threads, chat?.blockedPeers, chat?.profile) {
                chat?.savedFriends().orEmpty()
            }
        val term = query.trim().removePrefix("@")
        val matches =
            remember(friends, term) {
                friends.filter {
                    it.name.contains(term, true) || it.username?.contains(term, true) == true
                }
            }
        val exact = runCatching { normalizeLookupUsername(query) }.getOrNull()
        fun current() =
            chat != null &&
                model.chat === chat &&
                model.authentication.userID == chat.userID &&
                chat.ready &&
                !chat.needsReauthentication
        fun open(id: UUID) {
            if (current() && id != chat?.profile?.id && id !in requireNotNull(chat).blockedPeers) {
                keyboard?.hide()
                model.openConversation(id)
            }
        }
        fun submit() {
            if (busy || !current() || exact == null) return
            val saved = friends.firstOrNull { it.username.equals(exact, ignoreCase = true) }
            if (saved != null) {
                open(saved.id)
                return
            }
            val active = requireNotNull(chat)
            busy = true
            error = null
            keyboard?.hide()
            scope.launch {
                performNewChatLookup(context, active, exact, ::current, ::open, { error = it }) {
                    busy = false
                }
            }
        }
        Scaffold { padding ->
            Box(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    Modifier.widthIn(max = 680.dp).fillMaxSize().testTag("new-chat-list"),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item {
                        TopBar(
                            model,
                            trailing = { ScreenSpot(R.drawable.vipi_spot_new_chat, editing) },
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = query,
                            onValueChange = {
                                query = it
                                error = null
                            },
                            enabled = !busy,
                            label = { Text(stringResource(R.string.new_chat_search)) },
                            singleLine = true,
                            colors = vipiTextFieldColors(),
                            keyboardOptions =
                                KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Search,
                                ),
                            keyboardActions = KeyboardActions(onSearch = { submit() }),
                            modifier =
                                Modifier.fillMaxWidth()
                                    .onFocusChanged { editing = it.isFocused }
                                    .testTag("new-chat-search"),
                        )
                    }
                    if (chat?.groups != null)
                        item {
                            NewChatGroupsActions(chat, current = ::current) { create ->
                                model.openGroups(create = create, query = query)
                            }
                        }
                    if (chat == null)
                        item { Text(stringResource(R.string.friends_sign_in_required)) }
                    else {
                        if (exact != null && friends.none { it.username.equals(exact, true) })
                            item {
                                TextButton(onClick = ::submit, enabled = !busy) {
                                    VipiBrandText(
                                        stringResource(R.string.new_chat_lookup, exact),
                                        useBrandTint = false,
                                    )
                                }
                            }
                        error?.let { failure ->
                            item("new-chat-error") {
                                Text(
                                    failure,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier =
                                        vipiAnimateItem(motionEnabled).semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        },
                                )
                            }
                        }
                        item {
                            NewChatInviteFooter(model) {
                                keyboard?.hide()
                                contactsOpen = true
                            }
                        }
                        item {
                            HorizontalDivider()
                            VipiBrandText(
                                stringResource(R.string.new_chat_saved),
                                style = MaterialTheme.typography.titleSmall,
                                modifier =
                                    Modifier.padding(top = 14.dp, bottom = 4.dp).semantics {
                                        heading()
                                    },
                            )
                        }
                        if (matches.isEmpty())
                            item {
                                VipiBrandText(
                                    stringResource(
                                        if (query.isBlank()) R.string.new_chat_empty
                                        else R.string.new_chat_no_matches
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        items(matches, key = { it.id }) { friend ->
                            SavedFriendRow(friend, motionEnabled) { open(friend.id) }
                        }
                    }
                }
            }
        }
        val owner = chat?.profile
        if (contactsOpen && owner != null) PhoneContactInvitations(model) { contactsOpen = false }
    }
}
