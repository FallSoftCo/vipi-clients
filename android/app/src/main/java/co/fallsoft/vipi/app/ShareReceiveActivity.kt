package co.fallsoft.vipi.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.GuestSessionStore
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.media.ShareEtiquetteMode
import co.fallsoft.vipi.media.ShareInboxStorage
import co.fallsoft.vipi.media.ShareItemDescriptor
import co.fallsoft.vipi.media.SharePayloadKind
import co.fallsoft.vipi.media.ShareRouteDestination
import co.fallsoft.vipi.media.ShareRoutingResult
import co.fallsoft.vipi.media.ShareTargetCore
import co.fallsoft.vipi.media.ShareTargetEntry
import co.fallsoft.vipi.media.StagedShareItem
import co.fallsoft.vipi.media.StagedShareRecord
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ShareReceiveBootstrap(
    val isSignedIn: Boolean,
    val isGuest: Boolean,
    val targets: List<ShareTargetEntry>,
    val staged: StagedShareRecord,
    val preselectedTarget: ShareTargetEntry?,
)

/**
 * Translucent bottom-sheet Activity receiving `ACTION_SEND` / `ACTION_SEND_MULTIPLE` shares. Copies
 * `content://` streams into private storage immediately while read grants are live, displays the
 * fast Smart Destination Sheet, honors Direct Share shortcut pre-selection, and never yanks the
 * user cold into [MainActivity] before selection.
 */
class ShareReceiveActivity : ComponentActivity() {
    @Volatile private var activeStagedShareId: String? = null
    @Volatile private var dispatched: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeStagedShareId =
            savedInstanceState?.getString(STATE_STAGED_SHARE_ID)?.takeIf { it.isNotBlank() }
        dispatched = savedInstanceState?.getBoolean(STATE_DISPATCHED, false) == true
        val meLabel = getString(R.string.share_target_me)
        setContent {
            VipiTheme(Appearance.SYSTEM) {
                ShareReceiveHost(
                    incoming = intent,
                    onLoadBootstrap = { targetIntent ->
                        withContext(Dispatchers.IO) {
                            loadBootstrap(
                                    appContext = applicationContext,
                                    incoming = targetIntent,
                                    meLabel = meLabel,
                                    restoredShareId = activeStagedShareId,
                                )
                                .also { loaded ->
                                    activeStagedShareId =
                                        loaded.staged.id.takeIf { it.isNotBlank() }
                                }
                        }
                    },
                    onDismiss = { staged ->
                        val idToDelete =
                            staged?.id?.takeIf { it.isNotBlank() } ?: activeStagedShareId
                        activeStagedShareId = null
                        if (!idToDelete.isNullOrBlank()) {
                            val dir = noBackupFilesDir
                            Thread { ShareInboxStorage.deleteStagedShare(dir, idToDelete) }.start()
                        }
                        finish()
                    },
                    onDispatch = { staged, targetId, destination, etiquette ->
                        dispatchToMain(staged, targetId, destination, etiquette)
                    },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        activeStagedShareId?.let { outState.putString(STATE_STAGED_SHARE_ID, it) }
        outState.putBoolean(STATE_DISPATCHED, dispatched)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && !dispatched) {
            val orphanId = activeStagedShareId
            activeStagedShareId = null
            if (!orphanId.isNullOrBlank()) {
                val dir = noBackupFilesDir
                Thread { ShareInboxStorage.deleteStagedShare(dir, orphanId) }.start()
            }
        }
    }

    private fun dispatchToMain(
        staged: StagedShareRecord,
        targetId: String,
        destination: ShareRouteDestination?,
        etiquette: ShareEtiquetteMode,
    ) {
        dispatched = true
        val launch =
            Intent()
                .setClassName(this, "co.fallsoft.vipi.MainActivity")
                .setAction(ACTION_HANDLE_STAGED_SHARE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_SHARE_ID, staged.id)
                .putExtra(EXTRA_TARGET_ID, targetId)
                .putExtra(EXTRA_ROUTE_DESTINATION, destination?.wireName)
                .putExtra(EXTRA_ETIQUETTE_MODE, etiquette.wireName)
        startActivity(launch)
        finish()
    }

    companion object {
        const val ACTION_HANDLE_STAGED_SHARE = "co.fallsoft.vipi.action.HANDLE_STAGED_SHARE"
        const val EXTRA_SHARE_ID = "co.fallsoft.vipi.extra.SHARE_ID"
        const val EXTRA_TARGET_ID = "co.fallsoft.vipi.extra.SHARE_TARGET_ID"
        const val EXTRA_ROUTE_DESTINATION = "co.fallsoft.vipi.extra.SHARE_DESTINATION"
        const val EXTRA_ETIQUETTE_MODE = "co.fallsoft.vipi.extra.SHARE_ETIQUETTE"
        const val TARGET_ME_ID = "me"
        private const val STATE_STAGED_SHARE_ID = "vipi_staged_share_id"
        private const val STATE_DISPATCHED = "vipi_share_dispatched"

        internal fun resolvePreselectedTarget(
            targets: List<ShareTargetEntry>,
            incoming: Intent?,
            stagedShortcutId: String? = null,
        ): ShareTargetEntry? {
            val targetId =
                ShareDirectShortcuts.resolvePreselectedTargetId(incoming, stagedShortcutId)
                    ?: return null
            return targets.firstOrNull { it.id == targetId }
        }

        internal fun loadBootstrap(
            appContext: Context,
            incoming: Intent,
            meLabel: String,
            restoredShareId: String? = null,
        ): ShareReceiveBootstrap {
            val records = PrivateRecords(appContext)
            val isSignedIn = !records.read("session")?.optString("userID").isNullOrBlank()
            val isGuest = isSignedIn && GuestSessionStore.load(records) != null
            return loadBootstrapWithAuthState(
                noBackupFilesDir = appContext.noBackupFilesDir,
                isSignedIn = isSignedIn,
                isGuest = isGuest,
                hasStreamUris = ShareInboxStorage.hasStreamUris(incoming),
                incoming = incoming,
                meLabel = meLabel,
                restoredShareId = restoredShareId,
                stageStreams = { ShareInboxStorage.stageIntentStreams(appContext, incoming) },
            )
        }

        internal fun loadBootstrapWithAuthState(
            noBackupFilesDir: File,
            isSignedIn: Boolean,
            isGuest: Boolean,
            hasStreamUris: Boolean,
            incoming: Intent?,
            meLabel: String,
            restoredShareId: String? = null,
            nowMs: Long = System.currentTimeMillis(),
            stageStreams: () -> StagedShareRecord,
        ): ShareReceiveBootstrap {
            ShareInboxStorage.sweepExpired(noBackupFilesDir, nowMs)
            val meTarget =
                ShareTargetEntry(
                    id = TARGET_ME_ID,
                    displayName = meLabel,
                    handle = null,
                    isGroup = false,
                    isMe = true,
                )
            val savedTargets =
                if (isSignedIn && !isGuest) {
                    ShareInboxStorage.loadTrustedTargets(noBackupFilesDir).filterNot { it.isMe }
                } else {
                    emptyList()
                }
            val targets = listOf(meTarget) + savedTargets
            if (!isSignedIn) {
                val emptyStaged =
                    StagedShareRecord(
                        id = "",
                        createdAtMs = nowMs,
                        items = emptyList(),
                        truncatedCount = 0,
                        rejectedCount = 0,
                    )
                return ShareReceiveBootstrap(
                    isSignedIn = false,
                    isGuest = false,
                    targets = targets,
                    staged = emptyStaged,
                    preselectedTarget = null,
                )
            }
            if (isGuest && hasStreamUris) {
                val blockedGuestMedia =
                    StagedShareRecord(
                        id = "",
                        createdAtMs = nowMs,
                        items =
                            listOf(
                                StagedShareItem(
                                    relativePath = null,
                                    descriptor = ShareItemDescriptor(kind = SharePayloadKind.FILE),
                                    spoofedExtension = false,
                                    rejectedReason = null,
                                )
                            ),
                        truncatedCount = 0,
                        rejectedCount = 0,
                    )
                return ShareReceiveBootstrap(
                    isSignedIn = true,
                    isGuest = true,
                    targets = targets,
                    staged = blockedGuestMedia,
                    preselectedTarget = null,
                )
            }
            val staged =
                restoredShareId?.let { ShareInboxStorage.loadStagedShare(noBackupFilesDir, it) }
                    ?: stageStreams()
            val preselected = resolvePreselectedTarget(targets, incoming, staged.shortcutTargetId)
            return ShareReceiveBootstrap(
                isSignedIn = true,
                isGuest = isGuest,
                targets = targets,
                staged = staged,
                preselectedTarget = preselected,
            )
        }
    }
}

@Composable
private fun ShareReceiveHost(
    incoming: Intent,
    onLoadBootstrap: suspend (Intent) -> ShareReceiveBootstrap,
    onDismiss: (StagedShareRecord?) -> Unit,
    onDispatch: (StagedShareRecord, String, ShareRouteDestination?, ShareEtiquetteMode) -> Unit,
) {
    var bootstrap by remember { mutableStateOf<ShareReceiveBootstrap?>(null) }
    var stageFailed by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var etiquette by remember { mutableStateOf(ShareEtiquetteMode.SEND_NOW) }
    var selectedDest by remember { mutableStateOf<ShareRouteDestination?>(null) }

    LaunchedEffect(incoming) {
        try {
            bootstrap = onLoadBootstrap(incoming)
        } catch (_: Exception) {
            stageFailed = true
        }
    }

    val staged = bootstrap?.staged
    val isSignedIn = bootstrap?.isSignedIn == true
    val isGuest = bootstrap?.isGuest == true
    val targets = bootstrap?.targets.orEmpty()
    val preselectedTarget = bootstrap?.preselectedTarget
    BackHandler { onDismiss(staged) }

    val routing =
        remember(staged, isGuest, isSignedIn) {
            ShareTargetCore.routeShare(
                items = staged?.acceptedDescriptors().orEmpty(),
                isGuest = isGuest,
                isSignedIn = isSignedIn,
            )
        }
    val effectiveDest = selectedDest ?: routing.primaryDestination
    val filteredTargets =
        remember(targets, searchQuery, preselectedTarget) {
            val base =
                if (searchQuery.isBlank()) targets
                else {
                    targets.filter {
                        it.displayName.contains(searchQuery, ignoreCase = true) ||
                            (it.handle?.contains(searchQuery, ignoreCase = true) == true)
                    }
                }
            if (preselectedTarget != null && searchQuery.isBlank()) {
                base.filterNot { it.id == preselectedTarget.id }
            } else {
                base
            }
        }

    Box(
        modifier =
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)).clickable {
                onDismiss(staged)
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().clickable(enabled = false) {},
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            tonalElevation = 6.dp,
        ) {
            ShareSheetBody(
                state =
                    ShareSheetUiState(
                        staged = staged,
                        stageFailed = stageFailed,
                        routing = routing,
                        searchQuery = searchQuery,
                        etiquette = etiquette,
                        selectedDest = effectiveDest,
                        preselectedTarget = preselectedTarget,
                        targets = filteredTargets,
                    ),
                onSearchChange = { searchQuery = it },
                onEtiquetteChange = { etiquette = it },
                onSelectDest = { selectedDest = it },
                onDismiss = { onDismiss(staged) },
                onPickTarget = { target ->
                    val current = staged ?: return@ShareSheetBody
                    onDispatch(current, target.id, effectiveDest, etiquette)
                },
            )
        }
    }
}

private data class ShareSheetUiState(
    val staged: StagedShareRecord?,
    val stageFailed: Boolean,
    val routing: ShareRoutingResult,
    val searchQuery: String,
    val etiquette: ShareEtiquetteMode,
    val selectedDest: ShareRouteDestination?,
    val preselectedTarget: ShareTargetEntry?,
    val targets: List<ShareTargetEntry>,
)

@Composable
private fun ShareSheetBody(
    state: ShareSheetUiState,
    onSearchChange: (String) -> Unit,
    onEtiquetteChange: (ShareEtiquetteMode) -> Unit,
    onSelectDest: (ShareRouteDestination) -> Unit,
    onDismiss: () -> Unit,
    onPickTarget: (ShareTargetEntry) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ShareSheetHeader(onDismiss = onDismiss)
        when {
            state.stageFailed -> Text(stringResource(R.string.share_stage_failed))
            state.staged == null -> Text(stringResource(R.string.share_preparing))
            state.routing.rejectedReason == "signed_out" ->
                co.fallsoft.vipi.ui.VipiBrandText(stringResource(R.string.share_signed_out_prompt))
            state.routing.rejectedReason == "guest_media_not_allowed" ->
                Text(stringResource(R.string.share_guest_media_blocked))
            state.routing.rejectedReason == "file_too_large" ->
                Text(stringResource(R.string.share_file_too_large))
            state.staged.acceptedDescriptors().isEmpty() ->
                co.fallsoft.vipi.ui.VipiBrandText(stringResource(R.string.share_unsupported_file))
            else -> {
                ShareRoutingNotices(staged = state.staged, routing = state.routing)
                ShareActionChipRow(
                    destinations = state.routing.availableDestinations,
                    selected = state.selectedDest,
                    onSelect = onSelectDest,
                )
                ShareEtiquetteRow(etiquette = state.etiquette, onChange = onEtiquetteChange)
                state.preselectedTarget?.let { preselected ->
                    Button(
                        onClick = { onPickTarget(preselected) },
                        modifier =
                            Modifier.fillMaxWidth()
                                .testTag("share-preselected-target-${preselected.id}"),
                    ) {
                        Text(stringResource(R.string.media_recipient, preselected.displayName))
                    }
                }
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.share_search_placeholder)) },
                )
                ShareTargetList(
                    targets = state.targets,
                    hasPreselected = state.preselectedTarget != null,
                    onPickTarget = onPickTarget,
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun ShareSheetHeader(onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        co.fallsoft.vipi.ui.VipiBrandText(
            text = stringResource(R.string.share_sheet_title),
            style = MaterialTheme.typography.titleMedium,
        )
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_action)) }
    }
}

@Composable
private fun ShareRoutingNotices(staged: StagedShareRecord, routing: ShareRoutingResult) {
    if (routing.truncatedCount > 0) {
        Text(
            text = stringResource(R.string.share_items_capped_notice, routing.truncatedCount),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (staged.rejectedCount > 0) {
        Text(
            text = stringResource(R.string.share_rejected_items_notice, staged.rejectedCount),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ShareActionChipRow(
    destinations: List<ShareRouteDestination>,
    selected: ShareRouteDestination?,
    onSelect: (ShareRouteDestination) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(destinations) { dest ->
            FilterChip(
                selected = dest == selected,
                onClick = { onSelect(dest) },
                label = { Text(stringResource(destinationLabelRes(dest))) },
            )
        }
    }
}

@Composable
private fun ShareEtiquetteRow(
    etiquette: ShareEtiquetteMode,
    onChange: (ShareEtiquetteMode) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ShareEtiquetteMode.entries) { mode ->
            FilterChip(
                selected = mode == etiquette,
                onClick = { onChange(mode) },
                label = { Text(stringResource(etiquetteLabelRes(mode))) },
            )
        }
    }
}

@Composable
private fun ShareTargetList(
    targets: List<ShareTargetEntry>,
    hasPreselected: Boolean,
    onPickTarget: (ShareTargetEntry) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(targets, key = { it.id }) { target ->
            if (hasPreselected) {
                OutlinedButton(
                    onClick = { onPickTarget(target) },
                    modifier = Modifier.fillMaxWidth().testTag("share-target-${target.id}"),
                ) {
                    Text(target.displayName)
                }
            } else {
                Button(
                    onClick = { onPickTarget(target) },
                    modifier = Modifier.fillMaxWidth().testTag("share-target-${target.id}"),
                ) {
                    Text(target.displayName)
                }
            }
        }
    }
}

internal fun destinationLabelRes(dest: ShareRouteDestination): Int =
    when (dest) {
        ShareRouteDestination.IMMERSION_BROWSER -> R.string.share_action_browser
        ShareRouteDestination.TRANSLATE_GRAMMAR -> R.string.share_action_translate
        ShareRouteDestination.OCR_PHOTO -> R.string.share_action_ocr
        ShareRouteDestination.CHAT_MEDIA -> R.string.share_action_send_media
        ShareRouteDestination.VOICE_MESSAGE -> R.string.share_action_voice
        ShareRouteDestination.CUSTOM_SOUND_CANDIDATE -> R.string.share_action_custom_sound
        ShareRouteDestination.WAYFIND -> R.string.share_action_wayfind
        ShareRouteDestination.ENCRYPTED_FILE -> R.string.share_action_encrypted_file
        ShareRouteDestination.IMPORT_HISTORY -> R.string.share_action_import_history
        ShareRouteDestination.IMPORT_AVATAR_PACK -> R.string.share_action_import_avatar
    }

internal fun etiquetteLabelRes(mode: ShareEtiquetteMode): Int =
    when (mode) {
        ShareEtiquetteMode.SEND_NOW -> R.string.share_etiquette_now
        ShareEtiquetteMode.SEND_QUIETLY -> R.string.share_etiquette_quiet
        ShareEtiquetteMode.NEXT_OPEN_WINDOW -> R.string.share_etiquette_next_open
    }
