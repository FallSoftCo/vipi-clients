package co.fallsoft.vipi.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.ui.vipiPalette

/**
 * Tactile card wrapper hosting the 4-beat [CharacterEtiquetteWizard] for embedded callers such as
 * `SpatialAuxiliaryDestination.ETIQUETTE` and [PrivacySettingsSection].
 */
@Composable
internal fun EtiquetteSettingsSection(
    chat: ChatSession,
    vault: MessageVault,
    meStore: MeSpaceStore? = null,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Rhythm & Etiquette",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                )
                Text(
                    "4-beat story",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                )
            }
            CharacterEtiquetteWizard(chat = chat, vault = vault, meStore = meStore)
        }
    }
}

/** Full-width modal bottom sheet launching the 4-beat [CharacterEtiquetteWizard] from Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EtiquetteWizardModalSheet(
    chat: ChatSession,
    vault: MessageVault,
    meStore: MeSpaceStore?,
    onDismiss: () -> Unit,
) {
    val palette = vipiPalette()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.canvas,
        contentColor = palette.ink,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Tune Vipi",
                fontFamily = FontFamily.Serif,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
            )
            CharacterEtiquetteWizard(
                chat = chat,
                vault = vault,
                meStore = meStore,
                onSaved = onDismiss,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
