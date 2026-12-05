package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.FullMessageGestures
import java.text.NumberFormat
import java.util.UUID
import kotlin.math.roundToInt

@Composable
internal fun AppliedReactionsBadge(
    reactions: Map<UUID, String>,
    author: (UUID) -> String,
    onOpenBar: () -> Unit,
) {
    if (reactions.isEmpty()) return
    var detail by remember { mutableStateOf(false) }
    val label = stringResource(R.string.message_reactions)
    val glyphs = reactions.values.distinct().take(3).joinToString("")
    val count = NumberFormat.getIntegerInstance().format(reactions.size)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .35f)),
        modifier =
            Modifier.semantics {
                    contentDescription = "$label: $count"
                    role = Role.Button
                }
                .clickable { detail = true },
    ) {
        Text(
            if (reactions.size == 1) glyphs else "$glyphs $count",
            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
        )
    }
    if (detail) {
        AlertDialog(
            onDismissRequest = { detail = false },
            title = { Text(stringResource(R.string.message_reactions)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    reactions.entries.forEach { (id, e) -> Text("$e  " + author(id)) }
                }
            },
            confirmButton = {
                TextButton({
                    detail = false
                    onOpenBar()
                }) {
                    Text(stringResource(R.string.message_react_action))
                }
            },
        )
    }
}

@Composable
internal fun ActionFooter(
    id: String,
    outgoing: Boolean,
    open: Boolean,
    openChange: (Boolean) -> Unit,
    actions: TranscriptActions,
    reactions: Map<UUID, String>,
    me: UUID,
    author: (UUID) -> String,
    copyText: String? = null,
    report: (() -> Unit)? = null,
    reply: () -> Unit,
    react: (String?) -> Unit,
    meta: @Composable () -> Unit,
) {
    var picker by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf("") }
    fun pick(emoji: String?) {
        openChange(false)
        actions.overlay = null
        picker = false
        react(emoji?.takeUnless { reactions[me] == it })
    }
    LaunchedEffect(open, id, reactions) {
        if (open) {
            val bounds = actions.hits[id]?.bounds ?: Rect.Zero
            actions.overlay =
                MessageOverlayRequest(
                    id = id,
                    bounds = bounds,
                    outgoing = outgoing,
                    reactions = reactions,
                    me = me,
                    copyText = copyText,
                    reply = {
                        openChange(false)
                        actions.overlay = null
                        reply()
                    },
                    react = ::pick,
                    openEmojiPicker = {
                        openChange(false)
                        actions.overlay = null
                        picker = true
                    },
                    report =
                        report?.let { onReport ->
                            {
                                openChange(false)
                                actions.overlay = null
                                onReport()
                            }
                        },
                    dismiss = {
                        openChange(false)
                        actions.overlay = null
                    },
                )
        } else if (actions.overlay?.id == id) {
            actions.overlay = null
        }
    }
    DisposableEffect(id) {
        onDispose { if (actions.overlay?.id == id) actions.overlay = null }
    }
    val pickerPrompt = picker
    Row(
        Modifier.heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        meta()
    }
    if (pickerPrompt)
        AlertDialog(
            onDismissRequest = { picker = false },
            title = { Text(stringResource(R.string.message_react_action)) },
            text = {
                Column {
                    listOf(listOf("🔥", "😍", "😮", "👏"), listOf("😢", "🙏", "✨", "💯")).forEach {
                        row ->
                        Row {
                            row.forEach { e ->
                                TextButton(
                                    { pick(e) },
                                    Modifier.weight(1f),
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text(e)
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        custom,
                        { custom = it.take(64) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.message_any_emoji)) },
                    )
                }
            },
            confirmButton = {
                TextButton({ pick(custom) }, enabled = ChatFeatures.validEmoji(custom)) {
                    Text(stringResource(R.string.message_react_action))
                }
            },
        )
}

@Composable
internal fun MessageReactionOverlayHost(gestures: FullMessageGestures) {
    val active = gestures.actions.overlay ?: return
    val context = LocalContext.current
    val density = LocalDensity.current
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    var pillWidthPx by remember { mutableIntStateOf(0) }
    var pillHeightPx by remember { mutableIntStateOf(0) }

    Box(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).onGloballyPositioned {
            rootBounds = it.boundsInWindow()
        }
    ) {
        if (rootBounds != Rect.Zero) {
            val bubbleLeft = (active.bounds.left - rootBounds.left).roundToInt()
            val bubbleRight = (active.bounds.right - rootBounds.left).roundToInt()
            val bubbleTop = (active.bounds.top - rootBounds.top).roundToInt()
            val bubbleBottom = (active.bounds.bottom - rootBounds.top).roundToInt()
            val rootW = rootBounds.width.roundToInt().coerceAtLeast(1)
            val rootH = rootBounds.height.roundToInt().coerceAtLeast(1)
            val marginPx = with(density) { 12.dp.roundToPx() }
            val gapPx = with(density) { 8.dp.roundToPx() }

            val pillX =
                if (active.outgoing)
                    (bubbleRight - pillWidthPx).coerceIn(
                        marginPx,
                        (rootW - pillWidthPx - marginPx).coerceAtLeast(marginPx),
                    )
                else
                    bubbleLeft.coerceIn(
                        marginPx,
                        (rootW - pillWidthPx - marginPx).coerceAtLeast(marginPx),
                    )

            val minY = marginPx
            val maxBottom = (rootH - pillHeightPx - marginPx).coerceAtLeast(minY)
            val desiredAboveY = bubbleTop - pillHeightPx - gapPx
            val fallbackBelowY = (bubbleBottom + gapPx).coerceIn(minY, maxBottom)
            val pillY = if (desiredAboveY >= minY) desiredAboveY else fallbackBelowY

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                modifier =
                    Modifier.onGloballyPositioned {
                            pillWidthPx = it.size.width
                            pillHeightPx = it.size.height
                        }
                        .offset { IntOffset(pillX, pillY) },
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf("👍", "❤️", "😂", "😮", "😢", "🙏").forEach { emoji ->
                        val selected = active.reactions[active.me] == emoji
                        Box(
                            Modifier.size(44.dp)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent,
                                    CircleShape,
                                )
                                .clickable { active.react(emoji) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(emoji, fontSize = 24.sp)
                        }
                    }
                    Box(
                        Modifier.padding(start = 2.dp)
                            .size(36.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                CircleShape,
                            )
                            .clickable(
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.message_more_emoji),
                                onClick = active.openEmojiPicker,
                            )
                            .semantics {
                                contentDescription = context.getString(R.string.message_more_emoji)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            null,
                            Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
