package co.fallsoft.vipi.groups

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.WalkieAudioMath
import co.fallsoft.vipi.chat.WalkieAudioPipeline
import co.fallsoft.vipi.chat.WalkieSendState
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import java.util.UUID

/**
 * Sleek thumb-zone bottom pull-up radio handle + Live Group Walkie Stage sheet.
 *
 * Dragging up (or tapping the radio handle) rises a warm Live Group Walkie Stage:
 * - Big **Hold-to-Talk Whole-Group Walkie Orb** with concentric golden radio wave rings driven by
 *   real `MicCapture` amplitude. Release encrypts & sends a real E2EE voice attachment to the
 *   group!
 * - **Quick Participant Whisper Chips** right above the thumb: hold any member to send a direct 1:1
 *   encrypted walkie straight to them!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupWalkiePullUpOverlay(
    chat: ChatSession,
    session: GroupsSession,
    group: GroupSnapshot?,
    repository: AttachmentRepository,
    blockedPeers: Set<UUID>,
    modifier: Modifier = Modifier,
) {
    val activeGroup = group ?: return
    val context = LocalContext.current
    val view = LocalView.current
    val palette = vipiPalette()
    val scope = rememberCoroutineScope()
    val pipeline = remember(scope) { WalkieAudioPipeline(scope) }
    DisposableEffect(pipeline) { onDispose { pipeline.cancel() } }

    var sheetOpen by remember(activeGroup.id) { mutableStateOf(false) }
    var statusNotice by remember(activeGroup.id) { mutableStateOf<String?>(null) }
    var activeWhisperPeer by remember(activeGroup.id) { mutableStateOf<GroupMember?>(null) }

    val micLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) statusNotice = "Microphone permission required for walkie"
        }

    fun ensureMicPermission(): Boolean {
        val ok =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (!ok) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        return ok
    }

    // Subtle thumb-zone pull-up radio handle pill at the bottom edge of Group Chat
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("group-walkie-pullup-handle")
                .semantics {
                    role = Role.Button
                    contentDescription = "Open group walkie-talkie"
                }
                .pointerInput(activeGroup.id) {
                    var dragUp = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragUp = 0f },
                        onVerticalDrag = { _, amount -> dragUp += amount },
                        onDragEnd = {
                            if (dragUp < -24f) {
                                VipiHaptics.selectionTick(view)
                                sheetOpen = true
                            }
                            dragUp = 0f
                        },
                        onDragCancel = { dragUp = 0f },
                    )
                }
                .clickable {
                    VipiHaptics.selectionTick(view)
                    sheetOpen = true
                },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier =
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(palette.surface.copy(alpha = 0.92f))
                    .border(0.75.dp, palette.action.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 3.dp),
        ) {
            Box(
                modifier =
                    Modifier.width(26.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.action.copy(alpha = 0.55f))
            )
            Icon(
                imageVector = Icons.Outlined.Radio,
                contentDescription = null,
                tint = palette.action,
                modifier = Modifier.size(13.dp),
            )
        }
    }

    if (!sheetOpen) return

    val whisperMembers =
        remember(activeGroup.members, session.account, blockedPeers) {
            activeGroup.members.filter { it.id != session.account && it.id !in blockedPeers }
        }

    ModalBottomSheet(
        onDismissRequest = {
            pipeline.cancel()
            activeWhisperPeer = null
            sheetOpen = false
        },
        containerColor = Color(0xFF1F182BL),
        contentColor = Color(0xFFFFF6ECL),
    ) {
        GroupWalkieSheetContent(
            chat = chat,
            session = session,
            activeGroup = activeGroup,
            repository = repository,
            pipeline = pipeline,
            whisperMembers = whisperMembers,
            activeWhisperPeer = activeWhisperPeer,
            statusNotice = statusNotice,
            onStatusNotice = { statusNotice = it },
            onSelectWhisperPeer = { activeWhisperPeer = it },
            onEnsureMicPermission = ::ensureMicPermission,
        )
    }
}

@Composable
private fun GroupWalkieSheetContent(
    chat: ChatSession,
    session: GroupsSession,
    activeGroup: GroupSnapshot,
    repository: AttachmentRepository,
    pipeline: WalkieAudioPipeline,
    whisperMembers: List<GroupMember>,
    activeWhisperPeer: GroupMember?,
    statusNotice: String?,
    onStatusNotice: (String?) -> Unit,
    onSelectWhisperPeer: (GroupMember?) -> Unit,
    onEnsureMicPermission: () -> Boolean,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val canSend = !chat.isGuest && chat.ready
    val commitWalkie: () -> Unit = {
        VipiHaptics.sendCommit(view)
        val whisperTarget = activeWhisperPeer
        if (whisperTarget != null) {
            val ref = ConversationRef.Direct(whisperTarget.id)
            val candidateLanguages =
                listOfNotNull(
                        chat.targetLanguage(ref),
                        chat.translationFor(ref)?.source,
                        Locale.getDefault().language,
                    )
                    .filter { it.isNotBlank() }
            pipeline.finishAndSendToDirect(
                chat = chat,
                peer = whisperTarget.id,
                repository = repository,
                workScope = chat.sessionMediaScope,
                onSent = { dur ->
                    onStatusNotice(
                        "Whisper sent (${WalkieAudioMath.formatDurationSeconds(dur)}) to ${whisperTarget.name}"
                    )
                },
                onError = { onStatusNotice(it) },
                context = context,
                candidateLanguageCodes = candidateLanguages,
            )
        } else {
            val ref = ConversationRef.Group(activeGroup.id)
            val candidateLanguages =
                listOfNotNull(
                        chat.targetLanguage(ref),
                        chat.translationFor(ref)?.source,
                        Locale.getDefault().language,
                    )
                    .filter { it.isNotBlank() }
            pipeline.finishAndSendToGroup(
                session = session,
                group = activeGroup,
                repository = repository,
                workScope = chat.sessionMediaScope,
                onSent = { dur ->
                    onStatusNotice(
                        "Sent (${WalkieAudioMath.formatDurationSeconds(dur)}) to ${activeGroup.title}"
                    )
                },
                onError = { onStatusNotice(it) },
                context = context,
                candidateLanguageCodes = candidateLanguages,
            )
        }
    }
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val targetLabel =
            activeWhisperPeer?.let { "Whisper to ${it.name}" }
                ?: "Live Walkie · ${activeGroup.title}"
        Text(
            text = targetLabel,
            color = Color(0xFFFFF6ECL),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        GroupWalkieRadioOrb(
            isRecording = pipeline.isRecording,
            isEncrypting = pipeline.state == WalkieSendState.ENCRYPTING,
            amplitude = pipeline.liveAmplitude,
            elapsedMs = pipeline.elapsedMs,
            targetName = activeWhisperPeer?.name ?: activeGroup.title,
            onPressStart = {
                if (!canSend) {
                    onStatusNotice("Connect before sending a walkie")
                    return@GroupWalkieRadioOrb false
                }
                if (!onEnsureMicPermission()) return@GroupWalkieRadioOrb false
                val key = activeWhisperPeer?.let { "whisper:${it.id}" } ?: "group:${activeGroup.id}"
                val started =
                    pipeline.startRecording(
                        context = context,
                        accountId = session.account,
                        targetKey = key,
                        onLimitReached = { commitWalkie() },
                        onFailure = { onStatusNotice(it) },
                    )
                if (started) {
                    VipiHaptics.voiceRecordStart(view)
                    onStatusNotice(null)
                }
                started
            },
            onPressRelease = { committed ->
                if (!pipeline.isRecording) return@GroupWalkieRadioOrb
                if (!committed) {
                    pipeline.cancel()
                    VipiHaptics.voiceDiscard(view)
                    return@GroupWalkieRadioOrb
                }
                commitWalkie()
            },
        )
        statusNotice?.let { msg ->
            Text(
                text = msg,
                color = Color(0xFFF7D6A8L),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
        }
        if (whisperMembers.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Quick Whisper (tap to switch target)",
                    color = Color(0xFFD6C7D8L),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item(key = "whole-group") {
                        WhisperTargetChip(
                            label = "Everyone",
                            selected = activeWhisperPeer == null,
                            onClick = {
                                VipiHaptics.selectionTick(view)
                                onSelectWhisperPeer(null)
                            },
                        )
                    }
                    items(whisperMembers, key = { it.id }) { member ->
                        val selected = activeWhisperPeer?.id == member.id
                        WhisperTargetChip(
                            label = member.name.substringBefore(' '),
                            selected = selected,
                            enabled = canSend,
                            onClick = {
                                VipiHaptics.selectionTick(view)
                                onSelectWhisperPeer(if (selected) null else member)
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun GroupWalkieRadioOrb(
    isRecording: Boolean,
    isEncrypting: Boolean,
    amplitude: Float,
    elapsedMs: Long,
    targetName: String,
    onPressStart: () -> Boolean,
    onPressRelease: (committed: Boolean) -> Unit,
) {
    val gold = Color(0xFFF5C97BL)
    val warmTerracotta = Color(0xFFD46A4AL)
    val latestOnPressStart by rememberUpdatedState(onPressStart)
    val latestOnPressRelease by rememberUpdatedState(onPressRelease)

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(210.dp)
                .testTag("group-walkie-orb")
                .semantics {
                    role = Role.Button
                    contentDescription = "Hold to talk to $targetName"
                    stateDescription =
                        when {
                            isEncrypting -> "Sending"
                            isRecording -> "Recording"
                            else -> "Ready"
                        }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            val started = latestOnPressStart()
                            val released = tryAwaitRelease()
                            if (started) {
                                latestOnPressRelease(released)
                            }
                        }
                    )
                },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val baseR = 54.dp.toPx()
            val ringCount = 3
            for (i in 1..ringCount) {
                val ampBoost = if (isRecording) amplitude * 24.dp.toPx() else 0f
                val r = baseR + i * 16.dp.toPx() + ampBoost * (i / 3f)
                val alpha =
                    if (isRecording) (0.55f - i * 0.14f + amplitude * 0.25f).coerceIn(0.08f, 0.8f)
                    else 0.12f
                drawCircle(
                    color = gold.copy(alpha = alpha),
                    radius = r,
                    center = center,
                    style =
                        Stroke(width = (1.5f + if (isRecording) amplitude * 2f else 0f).dp.toPx()),
                )
            }
            drawCircle(
                brush =
                    Brush.radialGradient(
                        listOf(
                            if (isRecording) Color(0xFFFFE5A8L) else gold.copy(alpha = 0.88f),
                            if (isRecording) warmTerracotta else Color(0xFFBA654CL),
                        ),
                        center = center,
                        radius = baseR * 1.1f,
                    ),
                radius = baseR + if (isRecording) amplitude * 8.dp.toPx() else 0f,
                center = center,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Outlined.Mic,
                contentDescription = null,
                tint = Color(0xFF22162AL),
                modifier = Modifier.size(30.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text =
                    when {
                        isEncrypting -> "Sending…"
                        isRecording -> WalkieAudioMath.formatDurationSeconds(elapsedMs)
                        else -> "Hold to talk"
                    },
                color = Color(0xFF22162AL),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun WhisperTargetChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.defaultMinSize(minHeight = 40.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) Color(0xFFF5C97BL) else Color.White.copy(alpha = 0.10f))
                .border(
                    1.dp,
                    if (selected) Color(0xFFF5C97BL) else Color.White.copy(alpha = 0.22f),
                    RoundedCornerShape(999.dp),
                )
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFF22162AL) else Color(0xFFFFF6ECL),
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
