package co.fallsoft.vipi.app

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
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
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ContactAvatar
import co.fallsoft.vipi.chat.ProfileAvatarEditor
import co.fallsoft.vipi.immersion.BergamotCatalog
import co.fallsoft.vipi.immersion.BergamotEnginePool
import co.fallsoft.vipi.immersion.GrammarPackStore
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.sounds.CustomSoundGlobalPolicy
import co.fallsoft.vipi.ui.ScreenSpot
import co.fallsoft.vipi.ui.vipiPalette

private val StudioSun = Color(0xFFF6B756)
private val StudioDawn = Color(0xFFF2AE8A)
private val StudioDusk = Color(0xFFE08C79)
private val StudioNight = Color(0xFF232B4A)
private val StudioCream = Color(0xFFFFF8EE)
private val StudioSage = Color(0xFF5D9482)
private val StudioSky = Color(0xFF7FA8C9)

/**
 * Counts real installed offline grammar & Bergamot translation packs on disk (`Dispatchers.IO`).
 */
internal fun resolveInstalledPackCount(context: Context): Int {
    val grammar = runCatching { GrammarPackStore.installedLanguages(context).size }.getOrDefault(0)
    val bergamot = runCatching {
        BergamotEnginePool.defaultOrNull(context)
            ?.installedLanguages(BergamotCatalog.SUPPORTED_CODES)
            ?.size ?: 0
    }
        .getOrDefault(0)
    return grammar + bergamot
}

@Composable
internal fun SettingsIdentityStudioCard(
    chat: ChatSession,
    profile: ChatProfile,
    onEditName: () -> Unit,
    onEditUsername: () -> Unit,
) {
    val context = LocalContext.current
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onEditName)
                    .semantics {
                        contentDescription = context.getString(R.string.edit_display_name_title)
                    }
                    .testTag("settings-edit-display-name-header"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ContactAvatar(profile.displayName, profile.id, diameter = 54.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            profile.displayName,
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        "@" + profile.username,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ScreenSpot(R.drawable.vipi_spot_settings)
            }
            ProfileAvatarEditor(chat, profile.id)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = palette.subdued,
                    border = BorderStroke(1.dp, palette.separator),
                    modifier =
                        Modifier.clickable(role = Role.Button, onClick = onEditUsername)
                            .testTag("settings-change-username"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            stringResource(R.string.settings_change_username),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.ink,
                        )
                        Text(
                            "@" + profile.username,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Hero warm atmospheric Sun/Moon gradient card opening the 4-beat Character Etiquette Wizard. */
@Composable
internal fun TuneVipiHeroCard(
    rhythmLabel: String,
    quietActive: Boolean,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    val dashStroke = remember {
        Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
    }
    val hillPath = remember { Path() }
    Surface(
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.55f)),
        shadowElevation = 2.dp,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 126.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .testTag("settings-hero-tune-vipi"),
    ) {
        Box(Modifier.fillMaxWidth().height(132.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(StudioDawn, StudioDusk, StudioNight))
                )
                drawArc(
                    color = StudioCream.copy(alpha = 0.40f),
                    startAngle = 190f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(size.width * 0.48f, size.height * 0.14f),
                    size = Size(size.width * 0.46f, size.height * 1.15f),
                    style = dashStroke,
                )
                hillPath.reset()
                hillPath.moveTo(0f, size.height)
                hillPath.lineTo(0f, size.height * 0.78f)
                hillPath.quadraticTo(
                    size.width * 0.52f,
                    size.height * 0.56f,
                    size.width,
                    size.height * 0.80f,
                )
                hillPath.lineTo(size.width, size.height)
                hillPath.close()
                drawPath(hillPath, color = Color(0xFF1D233D).copy(alpha = 0.40f))
                // Rising Sun orb
                drawCircle(
                    StudioSun.copy(alpha = 0.30f),
                    26f,
                    Offset(size.width * 0.62f, size.height * 0.34f),
                )
                drawCircle(StudioSun, 13f, Offset(size.width * 0.62f, size.height * 0.34f))
                // Crescent Moon orb
                drawCircle(
                    StudioCream.copy(alpha = 0.24f),
                    22f,
                    Offset(size.width * 0.86f, size.height * 0.30f),
                )
                drawCircle(StudioCream, 11f, Offset(size.width * 0.86f, size.height * 0.30f))
                drawCircle(StudioNight, 8.5f, Offset(size.width * 0.875f, size.height * 0.28f))
            }
            Column(
                modifier = Modifier.align(Alignment.CenterStart).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.24f)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            null,
                            tint = StudioSun,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            if (quietActive) "Quiet Hold Active" else "Guided Story",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCream,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Text(
                    "Tune Vipi",
                    fontFamily = FontFamily.Serif,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = StudioCream,
                )
                Text(
                    rhythmLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioCream.copy(alpha = 0.90f),
                )
            }
            Surface(
                shape = CircleShape,
                color = StudioCream.copy(alpha = 0.22f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp).size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = StudioCream,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun BentoTileShell(
    tag: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
        modifier =
            modifier
                .heightIn(min = 126.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .testTag(tag),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            content()
        }
    }
}

/** 1. Immersion Lens tile with live miniature chat bubble preview + 1-tap Shallow ↔ Deep toggle. */
@Composable
internal fun ImmersionLensBentoTile(
    mode: ImmersionMode,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    val palette = vipiPalette()
    val isDeep = mode == ImmersionMode.FULL_MESSAGES
    val accent = if (isDeep) palette.action else StudioSun
    BentoTileShell(
        tag = "settings-bento-immersion",
        accent = accent,
        modifier = modifier,
        onClick = onToggle,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Immersion",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
            )
            Surface(shape = CircleShape, color = accent.copy(alpha = 0.18f)) {
                Text(
                    if (isDeep) "DEEP" else "SHALLOW",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.ink,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        // Miniature live chat bubble preview
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = palette.incoming,
            border = BorderStroke(1.dp, palette.separator),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                if (isDeep) "Nos vemos mañana!" else "See you mañana!",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Tap to flip lens",
            style = MaterialTheme.typography.labelSmall,
            color = palette.secondary,
        )
    }
}

/** 2. Place, Building & Sky tile reading live from MeSpaceStore. */
@Composable
internal fun PlaceHorizonBentoTile(
    placeName: String,
    buildingLabel: String,
    skyTop: Color,
    skyHorizon: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    val roofPath = remember { Path() }
    BentoTileShell(
        tag = "settings-bento-place",
        accent = StudioSky,
        modifier = modifier,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Place & Sky",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
            )
            Box(
                modifier =
                    Modifier.size(width = 46.dp, height = 26.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Brush.verticalGradient(listOf(skyTop, skyHorizon)))
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(StudioSun, 5f, Offset(size.width * 0.72f, size.height * 0.34f))
                    // Tiny house silhouette
                    drawRect(
                        Color(0xFF2B2A38),
                        Offset(size.width * 0.20f, size.height * 0.56f),
                        Size(18f, 14f),
                    )
                    roofPath.reset()
                    roofPath.moveTo(size.width * 0.16f, size.height * 0.56f)
                    roofPath.lineTo(size.width * 0.20f + 9f, size.height * 0.32f)
                    roofPath.lineTo(size.width * 0.20f + 22f, size.height * 0.56f)
                    roofPath.close()
                    drawPath(roofPath, Color(0xFF2B2A38))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            placeName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            buildingLabel,
            style = MaterialTheme.typography.labelSmall,
            color = palette.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 3. Rhythm & Etiquette Story tile. */
@Composable
internal fun RhythmStoryBentoTile(
    wakeText: String,
    sleepText: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    BentoTileShell(
        tag = "settings-bento-rhythm",
        accent = StudioDusk,
        modifier = modifier,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Rhythm",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    Icons.Outlined.WbSunny,
                    null,
                    tint = StudioSun,
                    modifier = Modifier.size(16.dp),
                )
                Icon(
                    Icons.Outlined.Bedtime,
                    null,
                    tint = StudioDusk,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "$wakeText · $sleepText",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "4-beat story wizard",
            style = MaterialTheme.typography.labelSmall,
            color = palette.secondary,
        )
    }
}

/** 4. Soundscapes tile with Canvas-drawn tactile waveform motif. */
@Composable
internal fun SoundscapesBentoTile(
    policy: CustomSoundGlobalPolicy,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    val policyBadge =
        when (policy) {
            CustomSoundGlobalPolicy.ALLOW_TRUSTED_FRIENDS -> "Friends"
            CustomSoundGlobalPolicy.ASK_PER_FRIEND -> "Ask First"
            CustomSoundGlobalPolicy.ALWAYS_DEFAULT -> "Default"
        }
    val barHeights = remember {
        floatArrayOf(0.32f, 0.72f, 0.48f, 0.96f, 0.60f, 0.84f, 0.40f, 0.68f, 0.30f)
    }
    BentoTileShell(
        tag = "settings-bento-sounds",
        accent = StudioDusk,
        modifier = modifier,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Sounds",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
            )
            Icon(Icons.Outlined.GraphicEq, null, tint = StudioDusk, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(26.dp)) {
            val step = size.width / barHeights.size
            val barW = step * 0.56f
            barHeights.forEachIndexed { idx, frac ->
                val h = size.height * frac
                drawRoundRect(
                    color = if (idx % 2 == 0) StudioDusk else StudioSun,
                    topLeft = Offset(idx * step + (step - barW) / 2f, (size.height - h) / 2f),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            policyBadge,
            style = MaterialTheme.typography.labelSmall,
            color = palette.secondary,
        )
    }
}

/** 5. Offline Language & Grammar Packs tile preserving `language-settings-link` testTag. */
@Composable
internal fun OfflinePacksBentoTile(
    packCount: Int?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    BentoTileShell(
        tag = "language-settings-link",
        accent = StudioSky,
        modifier = modifier,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Offline Packs",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.Outlined.Translate, null, tint = StudioSky, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(10.dp))
        Surface(shape = CircleShape, color = StudioSky.copy(alpha = 0.16f)) {
            Text(
                if (packCount == null) "Checking…" else "$packCount ready",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.languages_downloads_title),
            style = MaterialTheme.typography.labelSmall,
            color = palette.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 6. Notifications & Delivery tile with live pulse dot. */
@Composable
internal fun NotificationsBentoTile(
    allowed: Boolean,
    previewsOn: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    val pulseColor = if (allowed) StudioSage else StudioDusk
    BentoTileShell(
        tag = "settings-bento-notifications",
        accent = pulseColor,
        modifier = modifier,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Alerts",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
            )
            Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(pulseColor))
        }
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Outlined.NotificationsActive,
                null,
                tint = pulseColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                if (allowed) "Active" else "Off",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (previewsOn) "Previews shown" else "Private lockscreen",
            style = MaterialTheme.typography.labelSmall,
            color = palette.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 7. Privacy, Keys & Encrypted Backup sculpted card. */
@Composable
internal fun PrivacyVaultBentoCard(
    showBackup: Boolean,
    onOpenBackup: () -> Unit,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, StudioSage.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().testTag("settings-bento-privacy"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioSage.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Shield,
                    null,
                    tint = StudioSage,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Privacy, Keys & Vault",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                )
                Text(
                    "End-to-end encrypted on your device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondary,
                )
            }
            if (showBackup) {
                Surface(
                    shape = CircleShape,
                    color = palette.subdued,
                    border = BorderStroke(1.dp, palette.separator),
                    modifier =
                        Modifier.clickable(role = Role.Button, onClick = onOpenBackup)
                            .testTag("settings-bento-backup"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Backup,
                            null,
                            tint = palette.ink,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            stringResource(R.string.backup_title),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.ink,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** 8. Sculptural Invite a Friend Card sharing `#from=<encoded name>` links. */
@Composable
internal fun InviteFriendStudioCard(
    busy: Boolean,
    error: Boolean,
    onShare: () -> Unit,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = StudioDawn.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, StudioDusk.copy(alpha = 0.45f)),
        modifier =
            Modifier.fillMaxWidth()
                .clickable(enabled = !busy, role = Role.Button, onClick = onShare)
                .testTag("settings-bento-invite"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier =
                        Modifier.size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(StudioDusk.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.CardGiftcard,
                        null,
                        tint = palette.ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.nav_invite),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.ink,
                    )
                    Text(
                        "Share your personal link with your name attached.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondary,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    null,
                    tint = palette.secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (error) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.invitation_share_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.failed,
                )
            }
        }
    }
}
