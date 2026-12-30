package co.fallsoft.vipi.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.formatEtiquetteTime
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun BeatSunAndMoonContent(
    state: EtiquetteWizardState,
    locale: Locale,
    is24Hour: Boolean,
    onOpenWakePicker: () -> Unit,
    onOpenSleepPicker: () -> Unit,
) {
    val palette = vipiPalette()
    val p = EtiquetteArtworkPalette
    val view = LocalView.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val quietHours = CelestialRhythmMath.quietDurationMinutes(state.sleepMin, state.wakeMin) / 60f
    val arcPath = remember { Path() }
    val dashedStroke = remember {
        Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, palette.separator),
            modifier = Modifier.fillMaxWidth().height(248.dp),
        ) {
            Canvas(
                modifier =
                    Modifier.fillMaxSize()
                        .pointerInput(state, isRtl) {
                            var editingWake = true
                            detectDragGestures(
                                onDragStart = { start ->
                                    val cx = size.width / 2f
                                    val cy = size.height * 0.72f
                                    val rx = size.width * 0.36f
                                    val ry = size.height * 0.56f
                                    val wRad =
                                        Math.toRadians(
                                            CelestialRhythmMath.minuteToArcAngleDeg(state.wakeMin)
                                                .toDouble()
                                        )
                                    val sRad =
                                        Math.toRadians(
                                            CelestialRhythmMath.minuteToArcAngleDeg(state.sleepMin)
                                                .toDouble()
                                        )
                                    val wCos = cos(wRad).toFloat() * if (isRtl) -1f else 1f
                                    val sCos = cos(sRad).toFloat() * if (isRtl) -1f else 1f
                                    val wx = cx + rx * wCos
                                    val wy = cy - (ry * sin(wRad)).toFloat()
                                    val sx = cx + rx * sCos
                                    val sy = cy - (ry * sin(sRad)).toFloat()
                                    editingWake =
                                        hypot(start.x - wx, start.y - wy) <=
                                            hypot(start.x - sx, start.y - sy)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val cx = size.width / 2f
                                    val cy = size.height * 0.72f
                                    val rx = (size.width * 0.36f).coerceAtLeast(1f)
                                    val ry = (size.height * 0.56f).coerceAtLeast(1f)
                                    val frac =
                                        CelestialRhythmMath.arcFractionFromOffset(
                                            dx = (change.position.x - cx) / rx,
                                            dy = (change.position.y - cy) / ry,
                                            isRtl = isRtl,
                                        )
                                    val snapped =
                                        CelestialRhythmMath.snapMinuteClamped(
                                            (frac * CelestialRhythmMath.MINUTES_PER_DAY)
                                                .roundToInt(),
                                            15,
                                        )
                                    if (editingWake) state.wakeMin = snapped
                                    else state.sleepMin = snapped
                                    state.savedBanner = false
                                },
                            )
                        }
                        .testTag("etiquette-celestial-arc")
            ) {
                val wakeWarmth = CelestialRhythmMath.skyBlendForMinute(state.wakeMin + 60)
                val skyLeft = lerp(p.DuskCoral, p.NoonBlue, wakeWarmth * 0.55f)
                val skyRight = p.NightIndigo
                val rtlSign = if (isRtl) -1f else 1f
                val skyStops =
                    if (isRtl) listOf(skyRight, p.DawnPeach, skyLeft)
                    else listOf(skyLeft, p.DawnPeach, skyRight)
                drawRect(brush = Brush.horizontalGradient(skyStops))
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f))
                        )
                )
                drawArc(
                    color = p.WarmCream.copy(alpha = 0.55f),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(size.width * 0.14f, size.height * 0.16f),
                    size = Size(size.width * 0.72f, size.height * 1.12f),
                    style = dashedStroke,
                )
                val cx = size.width / 2f
                val cy = size.height * 0.72f
                val rx = size.width * 0.36f
                val ry = size.height * 0.56f
                drawHorizonMound(
                    arcPath,
                    color = Color(0xFF2F334A).copy(alpha = 0.55f),
                    yRatio = 0.78f,
                )
                val wRad =
                    Math.toRadians(
                        CelestialRhythmMath.minuteToArcAngleDeg(state.wakeMin).toDouble()
                    )
                val sunCenter =
                    Offset(
                        cx + (rx * cos(wRad)).toFloat() * rtlSign,
                        cy - (ry * sin(wRad)).toFloat(),
                    )
                drawCircle(p.SunGold.copy(alpha = 0.30f), radius = 26f, center = sunCenter)
                drawCircle(p.SunGold, radius = 14f, center = sunCenter)
                val sRad =
                    Math.toRadians(
                        CelestialRhythmMath.minuteToArcAngleDeg(state.sleepMin).toDouble()
                    )
                val moonCenter =
                    Offset(
                        cx + (rx * cos(sRad)).toFloat() * rtlSign,
                        cy - (ry * sin(sRad)).toFloat(),
                    )
                drawCircle(p.LanternGlow.copy(alpha = 0.26f), radius = 24f, center = moonCenter)
                drawCircle(p.WarmCream, radius = 12f, center = moonCenter)
                drawCircle(
                    skyRight,
                    radius = 9.5f,
                    center = Offset(moonCenter.x + 5f * rtlSign, moonCenter.y - 3f),
                )
                val morningX = size.width * if (isRtl) 0.83f else 0.17f
                val eveningX = size.width * if (isRtl) 0.17f else 0.83f
                drawMorningVipiCharacter(Offset(morningX, size.height * 0.80f), arcPath)
                drawEveningVipiCharacter(Offset(eveningX, size.height * 0.80f))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TimeTunePill(
                icon = Icons.Outlined.WbSunny,
                accent = p.SunGold,
                label = "Morning Wake",
                value = CelestialRhythmMath.formatMinute(state.wakeMin, locale, is24Hour),
                onMinus = {
                    VipiHaptics.selectionTick(view)
                    state.wakeMin = CelestialRhythmMath.clampMinuteOfDay(state.wakeMin - 15)
                    state.savedBanner = false
                },
                onPlus = {
                    VipiHaptics.selectionTick(view)
                    state.wakeMin = CelestialRhythmMath.clampMinuteOfDay(state.wakeMin + 15)
                    state.savedBanner = false
                },
                onTapValue = onOpenWakePicker,
                modifier = Modifier.weight(1f).testTag("etiquette-wake-pill"),
            )
            TimeTunePill(
                icon = Icons.Outlined.Bedtime,
                accent = p.LanternGlow,
                label = "Night Sleep",
                value = CelestialRhythmMath.formatMinute(state.sleepMin, locale, is24Hour),
                onMinus = {
                    VipiHaptics.selectionTick(view)
                    state.sleepMin = CelestialRhythmMath.clampMinuteOfDay(state.sleepMin - 15)
                    state.savedBanner = false
                },
                onPlus = {
                    VipiHaptics.selectionTick(view)
                    state.sleepMin = CelestialRhythmMath.clampMinuteOfDay(state.sleepMin + 15)
                    state.savedBanner = false
                },
                onTapValue = onOpenSleepPicker,
                modifier = Modifier.weight(1f).testTag("etiquette-sleep-pill"),
            )
        }
        Text(
            String.format(
                locale,
                "Drag the Sun or Moon along the sky arc — %.1f quiet hours each night.",
                quietHours,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = palette.secondary,
        )
    }
}

@Composable
internal fun BeatQuietHoldsContent(
    state: EtiquetteWizardState,
    locale: Locale,
    is24Hour: Boolean,
    onToggleShareRoutine: (Boolean) -> Unit,
    onToggleServerQuiet: (Boolean) -> Unit,
) {
    val palette = vipiPalette()
    val p = EtiquetteArtworkPalette
    val blanketPath = remember { Path() }
    val wakeText = CelestialRhythmMath.formatMinute(state.wakeMin, locale, is24Hour)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, palette.separator),
            modifier = Modifier.fillMaxWidth().height(240.dp),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(brush = Brush.verticalGradient(listOf(p.NightDeep, p.NightIndigo)))
                val winLeft = size.width * 0.56f
                val winTop = size.height * 0.14f
                val winW = size.width * 0.30f
                val winH = size.height * 0.48f
                drawRoundRect(
                    Color(0xFF0E1326),
                    Offset(winLeft, winTop),
                    Size(winW, winH),
                    CornerRadius(14f, 14f),
                )
                drawRoundRect(
                    p.WarmCream.copy(alpha = 0.28f),
                    Offset(winLeft, winTop),
                    Size(winW, winH),
                    CornerRadius(14f, 14f),
                    style = Stroke(3f),
                )
                drawCircle(
                    p.WarmCream.copy(alpha = 0.75f),
                    2.5f,
                    Offset(winLeft + winW * 0.22f, winTop + winH * 0.25f),
                )
                drawCircle(
                    p.WarmCream.copy(alpha = 0.55f),
                    2f,
                    Offset(winLeft + winW * 0.78f, winTop + winH * 0.18f),
                )
                drawCircle(
                    p.WarmCream.copy(alpha = 0.7f),
                    2f,
                    Offset(winLeft + winW * 0.65f, winTop + winH * 0.74f),
                )
                val lc = Offset(winLeft + winW * 0.50f, winTop + winH * 0.54f)
                drawCircle(p.LanternGlow.copy(alpha = 0.22f), 38f, lc)
                drawCircle(p.LanternGlow.copy(alpha = 0.42f), 22f, lc)
                drawRoundRect(
                    p.LanternAmber,
                    Offset(lc.x - 11f, lc.y - 14f),
                    Size(22f, 26f),
                    CornerRadius(8f, 8f),
                )
                drawRoundRect(
                    p.LanternGlow,
                    Offset(lc.x - 7f, lc.y - 9f),
                    Size(14f, 16f),
                    CornerRadius(5f, 5f),
                )
                drawSleepingVipiCharacter(
                    Offset(size.width * 0.29f, size.height * 0.76f),
                    blanketPath,
                )
            }
        }
        Text(
            "Late messages wait like a glowing paper lantern outside your window and greet you warmly at $wakeText.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.ink,
        )
        WizardToggleCard(
            icon = Icons.Outlined.Schedule,
            accent = p.DuskCoral,
            title = stringResource(R.string.etiquette_settings_share_routine),
            subtitle = stringResource(R.string.etiquette_settings_share_routine_detail),
            checked = state.shareRoutineHint,
            enabled = state.loaded,
            tag = "settings-share-routine",
            onChange = onToggleShareRoutine,
        )
        WizardToggleCard(
            icon = Icons.Outlined.Shield,
            accent = p.LanternGlow,
            title = stringResource(R.string.etiquette_settings_server_quiet),
            subtitle = stringResource(R.string.etiquette_settings_server_quiet_detail),
            checked = state.serverQuietWindow,
            enabled = state.loaded,
            tag = "settings-server-quiet-window",
            onChange = onToggleServerQuiet,
        )
    }
}

@Composable
internal fun BeatWhoCanKnockContent(
    state: EtiquetteWizardState,
    onToggleSlowerWeekends: (Boolean) -> Unit,
    onToggleGentleChimes: (Boolean) -> Unit,
    onToggleUrgentKnock: (Boolean) -> Unit,
) {
    val palette = vipiPalette()
    val p = EtiquetteArtworkPalette
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, palette.separator),
            modifier = Modifier.fillMaxWidth().height(232.dp),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color(0xFF3E313D), Color(0xFF6B4C48)))
                )
                val doorLeft = size.width * 0.62f
                val doorTop = size.height * 0.14f
                val doorW = size.width * 0.24f
                val doorH = size.height * 0.78f
                drawRoundRect(
                    Color(0xFF2B2029),
                    Offset(doorLeft, doorTop),
                    Size(doorW, doorH),
                    CornerRadius(24f, 24f),
                )
                val lamp = Offset(doorLeft + doorW * 0.14f, doorTop + doorH * 0.26f)
                val ringAlpha =
                    if (state.urgentKnockEnabled || state.gentleFriendChimes) 0.30f else 0.12f
                drawCircle(p.LanternGlow.copy(alpha = ringAlpha * 0.45f), 54f, lamp)
                drawCircle(p.LanternGlow.copy(alpha = ringAlpha), 30f, lamp)
                drawCircle(p.LanternGlow, 9f, lamp)
                drawDoorwayVipiCharacter(Offset(size.width * 0.32f, size.height * 0.78f))
            }
        }
        WizardToggleCard(
            icon = Icons.Outlined.Weekend,
            accent = p.DawnPeach,
            title = "Slower Weekends",
            subtitle = "Ease morning wake & quiet rhythm softly on Saturdays and Sundays.",
            checked = state.slowerWeekends,
            enabled = state.loaded,
            tag = "etiquette-slower-weekends",
            onChange = onToggleSlowerWeekends,
        )
        WizardToggleCard(
            icon = Icons.Outlined.NotificationsActive,
            accent = p.SunGold,
            title = "Gentle Friend Chimes",
            subtitle = "Keep soft warmth for trusted friends instead of sharp alerts.",
            checked = state.gentleFriendChimes,
            enabled = state.loaded,
            tag = "etiquette-gentle-chimes",
            onChange = onToggleGentleChimes,
        )
        WizardToggleCard(
            icon = Icons.Outlined.Call,
            accent = p.CharacterTerracotta,
            title = stringResource(R.string.etiquette_settings_urgent_knock),
            subtitle = stringResource(R.string.etiquette_settings_urgent_knock_detail),
            checked = state.urgentKnockEnabled,
            enabled = state.loaded,
            tag = "etiquette-urgent-knock-toggle",
            onChange = onToggleUrgentKnock,
        )
    }
}

@Composable
internal fun BeatHorizonPreviewContent(
    chat: ChatSession,
    state: EtiquetteWizardState,
    locale: Locale,
    is24Hour: Boolean,
    onPauseTonight: () -> Unit,
    onResumeRoutine: () -> Unit,
    onSaveMyRhythm: () -> Unit,
) {
    val palette = vipiPalette()
    val p = EtiquetteArtworkPalette
    val nowMs = chat.effectiveServerNowMs
    val activePause = state.activeException?.takeIf { it.expiresAtMs > nowMs }
    val hillPath = remember { Path() }
    val wakeStr = CelestialRhythmMath.formatMinute(state.wakeMin, locale, is24Hour)
    val sleepStr = CelestialRhythmMath.formatMinute(state.sleepMin, locale, is24Hour)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, palette.separator),
            modifier = Modifier.fillMaxWidth().height(236.dp),
        ) {
            Box(Modifier.fillMaxSize()) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(
                        brush =
                            Brush.horizontalGradient(
                                listOf(p.DawnPeach, p.NoonBlue, p.DuskCoral, p.NightIndigo)
                            )
                    )
                    drawHorizonMound(hillPath, Color(0xFF282E46).copy(alpha = 0.65f), 0.72f)
                    drawCircle(p.SunGold, 22f, Offset(size.width * 0.22f, size.height * 0.34f))
                    drawCircle(p.WarmCream, 16f, Offset(size.width * 0.80f, size.height * 0.30f))
                    drawCircle(p.NightIndigo, 12f, Offset(size.width * 0.82f, size.height * 0.28f))
                }
                Box(
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.42f to Color.Transparent,
                                1f to Color(0xFF1A1320).copy(alpha = 0.84f),
                            )
                        )
                )
                Column(
                    modifier = Modifier.align(Alignment.BottomStart).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        "$wakeStr  →  $sleepStr",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFFBF5),
                    )
                    Text(
                        if (activePause != null) "Paused tonight"
                        else if (state.serverQuietWindow) "Lantern quiet hold + coarse server hold"
                        else "Lantern quiet hold on-device",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFFBF5).copy(alpha = 0.90f),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SummaryChip(
                "Weekends: ${if (state.slowerWeekends) "Slower" else "Same"}",
                Modifier.weight(1f),
            )
            SummaryChip(
                "Chimes: ${if (state.gentleFriendChimes) "Gentle" else "Standard"}",
                Modifier.weight(1f),
            )
        }
        if (activePause != null) {
            val endClock =
                formatEtiquetteTime(activePause.expiresAtMs, null, locale, is24Hour, nowMs)
            OutlinedButton(
                onClick = onResumeRoutine,
                enabled = state.loaded,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("etiquette-resume-routine"),
            ) {
                Text("${stringResource(R.string.etiquette_settings_resume_action)} ($endClock)")
            }
        } else {
            OutlinedButton(
                onClick = onPauseTonight,
                enabled = state.loaded,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("etiquette-pause-tonight"),
            ) {
                Icon(Icons.Outlined.Bedtime, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.etiquette_settings_pause_tonight))
            }
        }
        Button(
            onClick = onSaveMyRhythm,
            enabled = state.loaded && !state.saving,
            shape = RoundedCornerShape(18.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.action,
                    contentColor = palette.onAction,
                ),
            modifier =
                Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("etiquette-save-rhythm"),
        ) {
            Icon(Icons.Outlined.Check, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (state.saving) "Saving…" else "Save My Rhythm",
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun SummaryChip(text: String, modifier: Modifier = Modifier) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.subdued,
        border = BorderStroke(1.dp, palette.separator),
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun TimeTunePill(
    icon: ImageVector,
    accent: Color,
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onTapValue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(16.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                    maxLines = 1,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onMinus,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(32.dp),
                ) {
                    Text("−", fontSize = 18.sp, color = palette.ink)
                }
                Text(
                    value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                    modifier = Modifier.clickable(onClick = onTapValue),
                )
                TextButton(
                    onClick = onPlus,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(32.dp),
                ) {
                    Text("+", fontSize = 18.sp, color = palette.ink)
                }
            }
        }
    }
}

@Composable
private fun WizardToggleCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (checked) accent.copy(alpha = 0.12f) else palette.surface,
        border = BorderStroke(1.dp, if (checked) accent.copy(alpha = 0.50f) else palette.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .testTag(tag)
                    .toggleable(
                        checked,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onChange,
                    )
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = palette.ink, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = palette.ink,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}
