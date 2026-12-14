package co.fallsoft.vipi.chat

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatMediaDrawerSheet(
    vault: VaultStore,
    ref: ConversationRef,
    title: String,
    isGroup: Boolean,
    blockedSenders: Set<UUID>,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    author: (UUID) -> String,
    openPhoto: (suspend (AttachmentManifest) -> Bitmap)?,
    onJumpToMessage: (UUID) -> Unit,
    onSavedChanged: () -> Unit = {},
    onOpenPlan: ((CollabWireObject) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val palette = vipiPalette()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var totalCount by
        remember(vault, ref) {
            mutableIntStateOf(
                runCatching { ChatMediaDrawerStore.readCounts(vault, ref).totalCount }
                    .getOrDefault(0)
            )
        }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.canvas,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
                .testTag("chat-media-drawer-sheet")
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.ink,
                    )
                    if (totalCount > 0) {
                        Text(
                            pluralStringResource(
                                R.plurals.drawer_item_count,
                                totalCount,
                                totalCount,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.secondary,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("chat-media-drawer-close"),
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        stringResource(R.string.drawer_close),
                        tint = palette.ink,
                    )
                }
            }
            ChatMediaDrawerBody(
                vault = vault,
                ref = ref,
                isGroup = isGroup,
                revision = 0,
                blockedSenders = blockedSenders,
                photoRepository = photoRepository,
                translation = translation,
                author = author,
                openPhoto = openPhoto,
                includePlansChip = true,
                onTotalCountChanged = { totalCount = it },
                onJumpToMessage = onJumpToMessage,
                onSavedChanged = onSavedChanged,
                onOpenPlan = onOpenPlan,
                onDismissParent = onDismiss,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
}
