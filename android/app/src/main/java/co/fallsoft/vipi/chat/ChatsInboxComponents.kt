package co.fallsoft.vipi.chat

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.LanguageChoiceMenu
import co.fallsoft.vipi.immersion.rememberPracticeLanguageSwitcher
import co.fallsoft.vipi.immersion.rememberPracticeOptions
import co.fallsoft.vipi.ui.VipiMark
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

@Composable
internal fun ChatsHeader(model: VipiModel) {
    val locale = LocalConfiguration.current.locales[0]
    val practice =
        Locale.forLanguageTag(model.targetLanguage).getDisplayLanguage(locale).replaceFirstChar {
            it.titlecase(locale)
        }
    val chatsLabel = stringResource(R.string.nav_chats)
    val settingsLabel = stringResource(R.string.nav_settings)
    val changeLanguage = stringResource(R.string.chats_practice_language)
    val textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val textWidth =
        with(LocalDensity.current) {
            (measurer.measure(practice, textStyle, softWrap = false).size.width + 1).toDp()
        }
    val capsulePadding = 14.dp
    val chevron = 18.dp
    val gap = 4.dp
    val labelWidth = textWidth + capsulePadding * 2 + gap + chevron
    var choosingLanguage by rememberSaveable { mutableStateOf(false) }
    val switcher =
        rememberPracticeLanguageSwitcher(
            source = model.knownLanguage,
            enabled = model.translationFactory == null,
            translation = model.chat?.translations,
        )
    val motionEnabled = rememberVipiMotionEnabled()
    val colors = MaterialTheme.colorScheme
    val languageControl: @Composable () -> Unit = {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                shape = CircleShape,
                color = colors.primary.copy(alpha = .10f).compositeOver(colors.surface),
                contentColor = colors.primary,
                border = BorderStroke(1.dp, colors.primary.copy(alpha = .32f)),
            ) {
                Row(
                    Modifier.testTag("inbox-practice-language")
                        .clickable(role = Role.Button, onClickLabel = changeLanguage) {
                            choosingLanguage = true
                        }
                        .semantics {
                            contentDescription = changeLanguage
                            stateDescription = practice
                        }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = capsulePadding, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    Text(
                        practice,
                        Modifier.weight(1f, fill = false)
                            .width(textWidth)
                            .testTag("inbox-practice-text"),
                        style = textStyle,
                        textAlign = TextAlign.Center,
                    )
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.size(chevron))
                }
            }
            if (choosingLanguage)
                LanguageChoiceMenu(
                    true,
                    model.targetLanguage,
                    rememberPracticeOptions().targets(model.knownLanguage, model.targetLanguage),
                    { choosingLanguage = false },
                    { selected ->
                        switcher.switchLanguage(selected) { model.selectTarget(selected) }
                    },
                )
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        // Reserve the larger flank on both sides of the actual center, including the gap.
        val flank = 60.dp + 8.dp
        val inlineWidth = maxWidth - flank * 2
        val inline = labelWidth <= inlineWidth
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().heightIn(min = if (inline) 72.dp else 60.dp)) {
                Box(
                    Modifier.align(Alignment.CenterStart)
                        .testTag("inbox-wordmark")
                        .clearAndSetSemantics {
                            contentDescription = "Vipi, $chatsLabel"
                            heading()
                        }
                ) {
                    VipiMark(size = 60)
                }
                IconButton(
                    onClick = { model.navigate(Screen.SETTINGS) },
                    modifier =
                        Modifier.align(Alignment.CenterEnd).semantics {
                            contentDescription = settingsLabel
                        },
                ) {
                    val profile = model.chat?.profile
                    if (profile != null)
                        ContactAvatar(profile.displayName.ifBlank { profile.username }, profile.id)
                    else Icon(Icons.Outlined.AccountCircle, null)
                }
                if (inline)
                    Box(Modifier.align(Alignment.Center).widthIn(max = inlineWidth)) {
                        languageControl()
                    }
            }
            if (!inline) Box(Modifier.padding(bottom = 8.dp)) { languageControl() }
            var lastDownloading by remember { mutableStateOf<String?>(null) }
            switcher.downloadingNames?.let { lastDownloading = it }
            AnimatedVisibility(
                visible = switcher.downloadingNames != null,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                lastDownloading?.let { names ->
                    Row(
                        Modifier.padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        Text(
                            stringResource(R.string.downloading_named_languages, names),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            var lastErrorNotice by remember { mutableStateOf<String?>(null) }
            switcher.errorNotice?.let { lastErrorNotice = it }
            AnimatedVisibility(
                visible = switcher.errorNotice != null,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                lastErrorNotice?.let { notice ->
                    TextButton(
                        onClick = {
                            switcher.requestModels(setOf(model.knownLanguage, model.targetLanguage))
                        }
                    ) {
                        Text(
                            notice,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun InboxConversationRow(
    chat: ChatSession,
    thread: ChatThread,
    streak: Int,
    modifier: Modifier = Modifier,
    open: () -> Unit,
) {
    val activeCallMe =
        remember(chat.revision, thread.peer) {
            val now = System.currentTimeMillis()
            chat.streakVault
                ?.let { CallMeStore.activeForPeer(it, thread.peer, now) }
                ?.takeIf { CallMeStateMachine.isInboxBadgeVisible(it, now) }
        }
    InboxRow(
        thread.peer,
        chat.name(thread.peer),
        thread.unread,
        thread.latest?.createdAt,
        streak,
        false,
        open,
        modifier = modifier,
    ) {
        if (activeCallMe != null) {
            CallMeInboxBadge(activeCallMe)
        } else {
            val latest = thread.latest
            if (latest == null) Text(stringResource(R.string.invitation_empty_thread))
            else {
                if (latest.outgoing) ChatDeliveryIcon(latest.state, deliveryLabel(latest.state))
                HomeTranslationPreview(chat, thread.peer, latest, thread.unread > 0)
            }
        }
    }
}

@Composable
internal fun InboxRow(
    id: UUID,
    name: String,
    unreadCount: Int,
    time: Long?,
    streak: Int,
    group: Boolean,
    open: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable () -> Unit,
) {
    val unread = unreadCount > 0
    val motionEnabled = rememberVipiMotionEnabled()
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val context = LocalContext.current
    val date = time?.let { timestampMs ->
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val sentDate = Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate()
        val dateFlags =
            when {
                sentDate == today -> DateUtils.FORMAT_SHOW_TIME
                ChronoUnit.DAYS.between(sentDate, today) in 1..6 ->
                    DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
                else ->
                    DateUtils.FORMAT_SHOW_DATE or
                        DateUtils.FORMAT_ABBREV_MONTH or
                        (if (sentDate.year == today.year) DateUtils.FORMAT_NO_YEAR
                        else DateUtils.FORMAT_SHOW_YEAR)
            }
        DateUtils.formatDateTime(context, timestampMs, dateFlags)
    }
    Row(
        modifier
            .fillMaxWidth()
            .testTag(if (group) "inbox-group-row-$id" else "inbox-row-$id")
            .clickable(role = Role.Button, onClick = open)
            .heightIn(min = 80.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (group)
            Surface(
                Modifier.size(54.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Forum, stringResource(R.string.groups_title))
                }
            }
        else ContactAvatar(name, id, diameter = 54.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val timestamp: @Composable () -> Unit = {
                if (date != null)
                    Text(
                        date,
                        Modifier.testTag("inbox-date-$id"),
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 13.sp,
                        color =
                            if (unread) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        name,
                        Modifier.weight(1f, fill = false),
                        fontSize = 18.sp,
                        lineHeight = 23.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium,
                        maxLines = if (largeText) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ChatStreakBadge(streak, group = group)
                }
                if (!largeText) timestamp()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    preview()
                }
                InboxUnreadBadge(id, unreadCount, motionEnabled = motionEnabled)
            }
            if (largeText) timestamp()
        }
    }
}

/**
 * Demand only previews intersecting the clipped window. Each row resolves its own conversation
 * language, while the encrypted owner is shared by pair.
 */
@Composable
internal fun HomeTranslationPreview(
    chat: ChatSession,
    peer: UUID,
    message: ChatItem,
    unread: Boolean,
) {
    InboxMessagePreview(
        chat,
        ConversationRef.Direct(peer),
        message.id.toString(),
        message.text,
        unread,
    )
}

@Composable
internal fun InboxMessagePreview(
    chat: ChatSession,
    ref: ConversationRef,
    id: String,
    text: String,
    unread: Boolean,
) {
    val owner = chat.translationFor(ref)
    var visible by remember(owner, id, text) { mutableStateOf(false) }
    DisposableEffect(owner, id, text, visible) {
        if (visible && owner != null) {
            owner.retain(id, text)
            owner.enqueue(id, text)
        }
        onDispose { if (visible) owner?.release(id, text) }
    }
    val state = owner?.state(id, text)
    val value = state?.value
    val preview = value?.let { it.practiceReading ?: it.practiceText } ?: text
    Box(
        Modifier.fillMaxWidth().onGloballyPositioned {
            val bounds = it.boundsInWindow()
            visible = bounds.width > 0f && bounds.height > 0f
        }
    ) {
        AnimatedInboxPreviewText(messageId = id, preview = preview, unread = unread)
    }
}
