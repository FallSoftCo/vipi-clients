package co.fallsoft.vipi.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NightlightRound
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.LivingHorizonActions
import co.fallsoft.vipi.horizon.LivingHorizonCanvas
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID

/**
 * Shared living-profile data model rendered identically for BOTH `VipiProfileShellMode.Self` (Floor
 * `-1` `"Me"`) and `VipiProfileShellMode.Contact` (1:1 conversation header sheet). Any future
 * `"Me"` feature added here automatically appears on contacts whenever shared.
 */
data class VipiLivingProfileData(
    val id: UUID,
    val displayName: String,
    val username: String?,
    val isGuest: Boolean = false,
    val placeId: String? = null,
    val localMinuteOfDay: Int = 540,
    val placeLabel: String? = null,
    val rhythmLabel: String? = null,
    val localTimeLabel: String? = null,
    val languagesSummary: String? = null,
)

/** Footer actions unique to Floor `-1` `"Me"` (`.self`). */
data class VipiProfileSelfActions(
    val onEditDisplayName: () -> Unit = {},
    val onOpenYourLook: () -> Unit = {},
    val onOpenRhythmWizard: () -> Unit = {},
    val onOpenAloneTime: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
)

/** Footer actions unique to 1:1 Contact profile (`.contact`). */
internal data class VipiProfileContactActions(
    val isBlocked: Boolean = false,
    val isMessageRequest: Boolean = false,
    val youKnown: String = "en",
    val youPractice: String = "es",
    val youMode: ImmersionMode = ImmersionMode.NEW_WORD,
    val peerLearningContext: LearningContextPayload? = null,
    val peerLocalTime: PeerLocalTimeStatus? = null,
    val globalSharingEnabled: Boolean = true,
    val chatSharingEnabled: Boolean = true,
    val mediaCounts: DrawerCountsState? = null,
    val onCall: (() -> Unit)? = null,
    val onAskCallBack: (() -> Unit)? = null,
    val onSearch: (() -> Unit)? = null,
    val onCustomSound: (() -> Unit)? = null,
    val onOpenMediaDrawer: (() -> Unit)? = null,
    val onOpenLanguageBridge: (() -> Unit)? = null,
    val onMatchPeerLanguage: ((String) -> Unit)? = null,
    val onToggleChatSharing: (Boolean) -> Unit = {},
    val onVerifyEncryption: () -> Unit = {},
    val onReport: () -> Unit = {},
    val onToggleBlock: () -> Unit = {},
    val onDeleteChat: () -> Unit = {},
)

/** Mode discriminator for the single unified `VipiProfileShell`. */
internal sealed interface VipiProfileShellMode {
    data class Self(
        val profile: VipiLivingProfileData,
        val actions: VipiProfileSelfActions,
    ) : VipiProfileShellMode

    data class Contact(
        val profile: VipiLivingProfileData,
        val actions: VipiProfileContactActions,
    ) : VipiProfileShellMode
}

/**
 * Shared Core hero + identity + calm editorial metadata line reused verbatim by BOTH Floor `-1`
 * `"Me"` and 1:1 Contact profile sheets.
 */
@Composable
fun VipiProfileShellHeaderCore(
    profile: VipiLivingProfileData,
    editableDisplayName: Boolean,
    onEditDisplayName: (() -> Unit)? = null,
    avatarHeroContent: (@Composable () -> Unit)? = null,
    trailingBackdropControls: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Column(modifier = modifier.fillMaxWidth()) {
        val hasSharedTime = editableDisplayName || !profile.localTimeLabel.isNullOrBlank()
        // Soft golden-hour dusk (~5:45 PM) when a contact has not shared their local time.
        val effectiveMinute =
            (if (hasSharedTime) profile.localMinuteOfDay else 1065).coerceIn(0, 1439)
        ProfileShellBackdropHero(
            placeId = profile.placeId,
            localMinuteOfDay = effectiveMinute,
            fadeColor =
                if (editableDisplayName) MaterialTheme.colorScheme.background
                else MaterialTheme.colorScheme.surface,
            trailingBackdropControls = trailingBackdropControls,
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Box(
                modifier =
                    Modifier.offset(y = (-34).dp)
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .border(2.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                        .border(1.dp, palette.separator.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (avatarHeroContent != null) avatarHeroContent()
                else ContactAvatar(profile.displayName, profile.id, diameter = 70.dp)
            }
            ProfileShellIdentityBlock(
                profile = profile,
                editableDisplayName = editableDisplayName,
                onEditDisplayName = onEditDisplayName,
            )
        }
    }
}

@Composable
private fun ProfileShellBackdropHero(
    placeId: String?,
    localMinuteOfDay: Int,
    fadeColor: Color,
    trailingBackdropControls: (@Composable () -> Unit)?,
) {
    val sharedPlaceId = placeId?.trim()?.takeIf { it.isNotEmpty() }
    val darkTheme = vipiPalette().canvas.luminance() < 0.5f
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(152.dp)
                .clipToBounds()
                .testTag(
                    if (sharedPlaceId != null) "profile-shell-backdrop-place"
                    else "profile-shell-backdrop-unshared"
                )
    ) {
        if (sharedPlaceId != null) {
            LivingHorizonCanvas(
                state =
                    LivingHorizonUiState(
                        expandFraction = 1.0f,
                        fullFillHeightDp = 152f,
                        localMinuteOfDay = localMinuteOfDay.coerceIn(0, 1439),
                        showInSpaceBroadcastStrip = false,
                        placeId = sharedPlaceId,
                        forcePlaceScene = true,
                    ),
                actions = LivingHorizonActions(),
                reduceMotionOverride = true,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            UnsharedLocationHorizonBackdrop(
                localMinuteOfDay = localMinuteOfDay.coerceIn(0, 1439),
                darkTheme = darkTheme,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.68f to Color.Transparent,
                            1f to fadeColor.copy(alpha = 0.92f),
                        )
                    )
        )
        if (trailingBackdropControls != null) {
            Box(
                modifier =
                    Modifier.align(Alignment.TopEnd).padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                trailingBackdropControls()
            }
        }
    }
}

/**
 * Honest atmospheric Horizon sky wash with gentle abstract rolling mist and horizon curves. Used
 * when `placeId == null` so Vipi never renders a false city skyline (e.g. Brooklyn Bridge).
 */
@Composable
private fun UnsharedLocationHorizonBackdrop(
    localMinuteOfDay: Int,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val wash =
        HorizonSceneGeometry.resolveSkyWash(
            localMinuteOfDay = localMinuteOfDay,
            darkTheme = darkTheme,
            aloneTimeActive = false,
            activeRitualWindow = false,
            expandFraction = 1f,
        )
    val zenith = Color(wash.zenithArgb)
    val upperMid = Color(wash.upperMidArgb)
    val lowerMid = Color(wash.lowerMidArgb)
    val horizonGlow = Color(wash.horizonGlowArgb)
    val distantHill = Color(wash.distantHillArgb)
    val meadow = Color(wash.foregroundMeadowArgb)
    val mistTint = if (darkTheme) Color(0xFFEDE2D6) else Color(0xFFFBF5EC)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(
            brush =
                Brush.verticalGradient(
                    0f to zenith,
                    0.34f to upperMid,
                    0.68f to lowerMid,
                    1f to horizonGlow,
                ),
            size = size,
        )
        // Soft ambient glow above the horizon line (no buildings, bridges, or landmarks).
        drawCircle(
            brush =
                Brush.radialGradient(
                    0f to horizonGlow.copy(alpha = if (darkTheme) 0.42f else 0.58f),
                    0.55f to mistTint.copy(alpha = if (darkTheme) 0.14f else 0.34f),
                    1f to Color.Transparent,
                    center = Offset(w * 0.62f, h * 0.62f),
                    radius = w * 0.52f,
                ),
            radius = w * 0.52f,
            center = Offset(w * 0.62f, h * 0.62f),
        )
        // Subtle distant atmospheric ridge.
        val farPath =
            Path().apply {
                moveTo(0f, h * 0.72f)
                cubicTo(w * 0.24f, h * 0.59f, w * 0.52f, h * 0.66f, w * 0.76f, h * 0.58f)
                cubicTo(w * 0.89f, h * 0.54f, w * 0.96f, h * 0.59f, w, h * 0.62f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
        drawPath(path = farPath, color = distantHill.copy(alpha = if (darkTheme) 0.44f else 0.36f))
        // Soft rolling mist veil across the valley.
        drawRect(
            brush =
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.45f to mistTint.copy(alpha = if (darkTheme) 0.12f else 0.34f),
                    1f to mistTint.copy(alpha = if (darkTheme) 0.04f else 0.12f),
                    startY = h * 0.52f,
                    endY = h * 0.86f,
                ),
            topLeft = Offset(0f, h * 0.52f),
            size = androidx.compose.ui.geometry.Size(w, h * 0.34f),
        )
        // Closer gentle horizon curve.
        val nearPath =
            Path().apply {
                moveTo(0f, h * 0.79f)
                cubicTo(w * 0.28f, h * 0.71f, w * 0.62f, h * 0.82f, w, h * 0.73f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
        drawPath(path = nearPath, color = meadow.copy(alpha = if (darkTheme) 0.38f else 0.26f))
    }
}

@Composable
private fun ProfileShellIdentityBlock(
    profile: VipiLivingProfileData,
    editableDisplayName: Boolean,
    onEditDisplayName: (() -> Unit)?,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val editA11y = stringResource(R.string.edit_display_name_title)
    val copiedMsg = stringResource(R.string.profile_handle_copied)
    Column(
        modifier = Modifier.offset(y = (-24).dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val nameRowModifier =
            if (editableDisplayName && onEditDisplayName != null) {
                Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) {
                        VipiHaptics.selectionTick(view)
                        onEditDisplayName()
                    }
                    .semantics { contentDescription = editA11y }
                    .padding(vertical = 2.dp)
                    .testTag("profile-shell-display-name-edit")
            } else {
                Modifier.testTag("profile-shell-display-name")
            }
        Row(
            modifier = nameRowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = profile.displayName,
                fontSize = 26.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (editableDisplayName && onEditDisplayName != null) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        ProfileShellMetaRow(profile = profile, context = context, copiedMsg = copiedMsg)
        ProfileShellEditorialMetaLine(profile = profile)
    }
}

@Composable
private fun ProfileShellMetaRow(
    profile: VipiLivingProfileData,
    context: Context,
    copiedMsg: String,
) {
    val view = LocalView.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        profile.username
            ?.takeIf { it.isNotBlank() }
            ?.let { rawHandle ->
                val handleText = "@${rawHandle.removePrefix("@")}"
                Row(
                    modifier =
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val cm =
                                    context.getSystemService(Context.CLIPBOARD_SERVICE)
                                        as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("username", handleText))
                                VipiHaptics.selectionTick(view)
                                Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                            }
                            .padding(vertical = 2.dp)
                            .testTag("profile-shell-handle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = handleText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(R.string.profile_copy_handle),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        if (profile.isGuest) {
            Text(
                text = "· ${stringResource(R.string.profile_guest_badge)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("profile-shell-guest-badge"),
            )
        }
    }
}

/**
 * Calm, borderless single-line editorial metadata directly beneath `@username` (e.g. `Williamsburg
 * · 9:41 AM · Japanese`). Zero bordered capsule pill soup.
 */
@Composable
private fun ProfileShellEditorialMetaLine(profile: VipiLivingProfileData) {
    val parts =
        listOfNotNull(
            profile.placeLabel?.trim()?.takeIf { it.isNotEmpty() },
            profile.localTimeLabel?.trim()?.takeIf { it.isNotEmpty() },
            profile.rhythmLabel?.trim()?.takeIf { it.isNotEmpty() },
            profile.languagesSummary?.trim()?.takeIf { it.isNotEmpty() },
        )
    if (parts.isEmpty()) return
    Text(
        text = parts.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp).testTag("profile-shell-living-modules"),
    )
}

/**
 * Unified `VipiProfileShell` composable used for BOTH Floor `-1` `"Me"` (`.Self`) and 1:1 Contact
 * profiles (`.Contact`).
 */
@Composable
internal fun VipiProfileShell(
    mode: VipiProfileShellMode,
    avatarHeroContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    when (mode) {
        is VipiProfileShellMode.Self ->
            Column(modifier = modifier.fillMaxWidth().testTag("vipi-profile-shell-self")) {
                VipiProfileShellHeaderCore(
                    profile = mode.profile,
                    editableDisplayName = true,
                    onEditDisplayName = mode.actions.onEditDisplayName,
                    avatarHeroContent = avatarHeroContent,
                )
                SelfFooterQuickLinks(mode.actions)
            }
        is VipiProfileShellMode.Contact ->
            Column(
                modifier =
                    modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(bottom = 24.dp)
                        .testTag("vipi-profile-shell-contact"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                VipiProfileShellHeaderCore(
                    profile = mode.profile,
                    editableDisplayName = false,
                    avatarHeroContent = avatarHeroContent,
                )
                ContactFooterSections(profile = mode.profile, actions = mode.actions)
            }
    }
}

@Composable
private fun SelfFooterQuickLinks(actions: VipiProfileSelfActions) {
    val palette = vipiPalette()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).offset(y = (-10).dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SelfActionChip(
            icon = Icons.Outlined.Palette,
            label = stringResource(R.string.profile_self_your_look),
            onClick = actions.onOpenYourLook,
            borderColor = palette.separator.copy(alpha = 0.7f),
            modifier = Modifier.weight(1f),
        )
        SelfActionChip(
            icon = Icons.Outlined.NightlightRound,
            label = stringResource(R.string.me_space_step_alone_time),
            onClick = actions.onOpenAloneTime,
            borderColor = palette.separator.copy(alpha = 0.7f),
            modifier = Modifier.weight(1f),
        )
        SelfActionChip(
            icon = Icons.Outlined.Settings,
            label = stringResource(R.string.settings_title),
            onClick = actions.onOpenSettings,
            borderColor = palette.separator.copy(alpha = 0.7f),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SelfActionChip(
    icon: ImageVector,
    label: String,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Surface(
        onClick = {
            VipiHaptics.selectionTick(view)
            onClick()
        },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.heightIn(min = 44.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun ChatProfile.toLivingProfileData(
    placeId: String? = null,
    localMinuteOfDay: Int = 540,
    placeLabel: String? = null,
    rhythmLabel: String? = null,
    localTimeLabel: String? = null,
    languagesSummary: String? = null,
): VipiLivingProfileData =
    VipiLivingProfileData(
        id = id,
        displayName = displayName,
        username = username,
        isGuest = isGuest,
        placeId = placeId,
        localMinuteOfDay = localMinuteOfDay,
        placeLabel = placeLabel,
        rhythmLabel = rhythmLabel,
        localTimeLabel = localTimeLabel,
        languagesSummary = languagesSummary,
    )
