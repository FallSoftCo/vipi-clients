package co.fallsoft.vipi.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.media.CallSessionState
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Pure-JVM audio-level & sky blending helpers for the Shared Living Horizon Call Stage. */
private fun DrawScope.drawSharedCallBackdrop(
    skyTop: Color,
    skyMid: Color,
    skyHorizon: Color,
    combinedAmp: Float,
    skylinePath: Path,
): Float {
    drawRect(
        brush =
            Brush.verticalGradient(
                0.0f to skyTop,
                0.55f to skyMid,
                0.86f to skyHorizon,
                1.0f to Color(0xFF281F36L),
            )
    )
    val sunCenter = Offset(size.width * 0.5f, size.height * 0.62f)
    drawCircle(
        brush =
            Brush.radialGradient(
                listOf(
                    Color(0xFFFFF2D5L).copy(alpha = 0.36f + combinedAmp * 0.14f),
                    Color(0xFFF3B58CL).copy(alpha = 0.16f),
                    Color.Transparent,
                ),
                center = sunCenter,
                radius = size.minDimension * 0.62f,
            ),
        radius = size.minDimension * 0.62f,
        center = sunCenter,
    )
    skylinePath.reset()
    skylinePath.apply {
        moveTo(0f, size.height * 0.78f)
        cubicTo(
            size.width * 0.25f,
            size.height * 0.66f,
            size.width * 0.45f,
            size.height * 0.75f,
            size.width * 0.5f,
            size.height * 0.72f,
        )
        cubicTo(
            size.width * 0.66f,
            size.height * 0.65f,
            size.width * 0.84f,
            size.height * 0.74f,
            size.width,
            size.height * 0.67f,
        )
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(skylinePath, color = Color(0xFF42314FL).copy(alpha = 0.76f))
    val groundY = size.height * 0.86f
    drawRect(
        color = Color(0xFF241B31L),
        topLeft = Offset(0f, groundY),
        size = Size(size.width, size.height - groundY),
    )
    return groundY
}

internal object CallHorizonMath {
    fun clampStageFraction(fraction: Float): Float = fraction.coerceIn(0.24f, 0.72f)

    fun blendSkyColors(localHour: Int, peerSeed: Int): Triple<Color, Color, Color> {
        val localPalette =
            when (localHour) {
                in 5..9 -> Triple(Color(0xFF3E4B7AL), Color(0xFFD68D7BL), Color(0xFFFAD2A4L))
                in 10..16 -> Triple(Color(0xFF4776A3L), Color(0xFF8CB4C9L), Color(0xFFF4DFC0L))
                in 17..20 -> Triple(Color(0xFF352C57L), Color(0xFFA95C6EL), Color(0xFFF6BE91L))
                else -> Triple(Color(0xFF1A1730L), Color(0xFF362A52L), Color(0xFF6B4C6AL))
            }
        val peerHourOffset = ((peerSeed and 0x0F) - 7).coerceIn(-6, 6)
        val peerHour = Math.floorMod(localHour + peerHourOffset, 24)
        val peerWarm = peerHour in 6..19
        val horizonAccent =
            if (peerWarm) {
                lerpColor(localPalette.third, Color(0xFFFCE0B5L), 0.35f)
            } else {
                lerpColor(localPalette.third, Color(0xFF9BA4C9L), 0.30f)
            }
        return Triple(localPalette.first, localPalette.second, horizonAccent)
    }

    private fun lerpColor(a: Color, b: Color, t: Float): Color {
        val f = t.coerceIn(0f, 1f)
        return Color(
            red = a.red + (b.red - a.red) * f,
            green = a.green + (b.green - a.green) * f,
            blue = a.blue + (b.blue - a.blue) * f,
            alpha = 1f,
        )
    }
}

/**
 * Shared Living Horizon Call Stage uniting local and peer skies with two warm gouache illustrated
 * participants holding phones to their ears talking across the skyline, live sound-wave ribbons
 * driven by [localAudioLevel] & [remoteAudioLevel], a floating glass status pill, and a smooth
 * draggable resize handle.
 */
@Composable
internal fun CallHorizonStage(
    call: ActiveVoiceCallState,
    statusText: String,
    localDisplayName: String,
    localPlaceId: String?,
    motionEnabled: Boolean,
    stageFraction: Float,
    onStageFractionDrag: (deltaPx: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLive = call.sessionState == CallSessionState.CONNECTED
    var ribbonPhase by remember { mutableFloatStateOf(0f) }
    val latestOnDrag by rememberUpdatedState(onStageFractionDrag)
    val skylinePath = remember { Path() }
    val ribbonPath = remember { Path() }
    val torsoPath = remember { Path() }
    val hairPath = remember { Path() }
    val shouldAnimate =
        motionEnabled && (isLive || call.sessionState == CallSessionState.CONNECTING)
    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) return@LaunchedEffect
        while (true) {
            ribbonPhase = (ribbonPhase + 0.14f) % (2f * PI.toFloat())
            delay(33L)
        }
    }

    val hour = remember { LocalTime.now().hour }
    val (skyTop, skyMid, skyHorizon) =
        remember(hour, call.peer) { CallHorizonMath.blendSkyColors(hour, call.peer.hashCode()) }
    val localAmp =
        if (call.muted || !call.sessionState.isActiveSession) 0f
        else call.localAudioLevel.coerceIn(0f, 1f)
    val remoteAmp =
        if (!call.sessionState.isActiveSession) 0f else call.remoteAudioLevel.coerceIn(0f, 1f)

    Box(
        modifier =
            modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Blended shared sky uniting your Horizon and your friend's sky.
            val groundY =
                drawSharedCallBackdrop(
                    skyTop,
                    skyMid,
                    skyHorizon,
                    localAmp + remoteAmp,
                    skylinePath,
                )

            // Live animated sound-wave ribbons arcing between the two callers!
            val leftEar = Offset(size.width * 0.24f, size.height * 0.61f)
            val rightEar = Offset(size.width * 0.76f, size.height * 0.61f)
            drawSoundRibbon(
                start = leftEar,
                end = rightEar,
                arcLift = -size.height * (0.14f + localAmp * 0.14f),
                amplitude = localAmp,
                phase = ribbonPhase,
                color = Color(0xFFFFE0A3L),
                direction = 1f,
                path = ribbonPath,
            )
            drawSoundRibbon(
                start = rightEar,
                end = leftEar,
                arcLift = -size.height * (0.09f + remoteAmp * 0.15f),
                amplitude = remoteAmp,
                phase = -ribbonPhase * 1.15f,
                color = Color(0xFFFAD0CCL),
                direction = -1f,
                path = ribbonPath,
            )

            // Warm gouache illustrated local caller (left) & remote friend (right) holding phones
            drawIllustratedCaller(
                centerX = size.width * 0.19f,
                groundY = groundY + 4.dp.toPx(),
                coatColor = Color(0xFFC9684EL),
                scarfColor = Color(0xFFF5D8B3L),
                facingRight = true,
                speakingLevel = localAmp,
                torsoPath = torsoPath,
                hairPath = hairPath,
            )
            drawIllustratedCaller(
                centerX = size.width * 0.81f,
                groundY = groundY + 4.dp.toPx(),
                coatColor = Color(0xFF567B8CL),
                scarfColor = Color(0xFFF7E2C6L),
                facingRight = false,
                speakingLevel = remoteAmp,
                torsoPath = torsoPath,
                hairPath = hairPath,
            )
        }

        // Top floating glass status pill (`Connected · 04:12 · 🔒 SAS`)
        Column(
            modifier =
                Modifier.align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier =
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF1A1426L).copy(alpha = 0.56f))
                        .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = Color(0xFFF5D6A8L),
                    modifier = Modifier.size(13.dp),
                )
                val sas = call.dtlsFingerprintPrefix
                Text(
                    text = statusText,
                    color = Color(0xFFFFF6ECL),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("call-status-line"),
                )
                if (sas != null) {
                    Text(
                        text = "· $sas",
                        color = Color(0xFFFFF6ECL),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("call-dtls-sas-code"),
                    )
                }
            }
            Text(
                text = call.peerName,
                color = Color(0xFFFFF6ECL),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("call-peer-name"),
            )
            if (!localPlaceId.isNullOrBlank()) {
                val placeLabel =
                    localPlaceId.substringAfterLast('/').replace('_', ' ').replaceFirstChar {
                        it.titlecase()
                    }
                Text(
                    text = "$localDisplayName ($placeLabel) ↔ ${call.peerName}",
                    color = Color(0xFFFFF6ECL).copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Bottom draggable resize handle between Horizon Stage & Live Chat
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("call-horizon-resize-handle")
                    .semantics { contentDescription = "Resize call stage" }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { change, dragAmount ->
                            change.consume()
                            latestOnDrag(dragAmount)
                        }
                    },
        ) {
            Box(
                modifier =
                    Modifier.width(44.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.56f))
            )
        }
    }
}

private fun DrawScope.drawSoundRibbon(
    start: Offset,
    end: Offset,
    arcLift: Float,
    amplitude: Float,
    phase: Float,
    color: Color,
    direction: Float,
    path: Path,
) {
    val steps = 28
    path.reset()
    for (i in 0..steps) {
        val t = i.toFloat() / steps.toFloat()
        val x = start.x + (end.x - start.x) * t
        val env = sin(t * PI).toFloat()
        val baseY = start.y + (end.y - start.y) * t + arcLift * env
        val wave = sin(t * 10f * direction + phase) * (1.5f + amplitude * 14f) * env
        val y = baseY + wave
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(
        path = path,
        color = color.copy(alpha = 0.28f + amplitude * 0.62f),
        style =
            Stroke(
                width = (1.6f + amplitude * 3.8f).dp.toPx(),
                cap = StrokeCap.Round,
            ),
    )
}

private fun DrawScope.drawIllustratedCaller(
    centerX: Float,
    groundY: Float,
    coatColor: Color,
    scarfColor: Color,
    facingRight: Boolean,
    speakingLevel: Float,
    torsoPath: Path,
    hairPath: Path,
) {
    val dir = if (facingRight) 1f else -1f
    val bob = speakingLevel * 3.dp.toPx()
    val headCenter = Offset(centerX, groundY - 62.dp.toPx() - bob)
    val headR = 13.5.dp.toPx()

    // Soft speaking aura ring
    if (speakingLevel > 0.04f) {
        drawCircle(
            color = Color(0xFFFFE5B4L).copy(alpha = speakingLevel * 0.42f),
            radius = headR * (1.35f + speakingLevel * 0.55f),
            center = headCenter,
        )
    }

    // Warm gouache coat / shoulders
    torsoPath.reset()
    torsoPath.apply {
        moveTo(centerX - 24.dp.toPx(), groundY)
        cubicTo(
            centerX - 23.dp.toPx(),
            groundY - 40.dp.toPx() - bob * 0.5f,
            centerX - 14.dp.toPx(),
            groundY - 50.dp.toPx() - bob * 0.5f,
            centerX,
            groundY - 50.dp.toPx() - bob * 0.5f,
        )
        cubicTo(
            centerX + 14.dp.toPx(),
            groundY - 50.dp.toPx() - bob * 0.5f,
            centerX + 23.dp.toPx(),
            groundY - 40.dp.toPx() - bob * 0.5f,
            centerX + 24.dp.toPx(),
            groundY,
        )
        close()
    }
    drawPath(torsoPath, color = coatColor)

    // Scarf collar
    drawRoundRect(
        color = scarfColor,
        topLeft = Offset(centerX - 13.dp.toPx(), groundY - 52.dp.toPx() - bob * 0.6f),
        size = Size(26.dp.toPx(), 7.dp.toPx()),
        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
    )

    // Head
    drawCircle(color = Color(0xFFF3D2B6L), radius = headR, center = headCenter)
    // Hair cap
    hairPath.reset()
    hairPath.apply {
        moveTo(headCenter.x - headR, headCenter.y - 2.dp.toPx())
        cubicTo(
            headCenter.x - headR,
            headCenter.y - headR * 1.35f,
            headCenter.x + headR,
            headCenter.y - headR * 1.35f,
            headCenter.x + headR,
            headCenter.y - 2.dp.toPx(),
        )
        close()
    }
    drawPath(hairPath, color = if (facingRight) Color(0xFF3E2924L) else Color(0xFF282B3CL))

    // Hand holding a warm phone handset right up to the ear facing the horizon
    val phonePos = Offset(headCenter.x + dir * (headR - 2.dp.toPx()), headCenter.y - 4.dp.toPx())
    drawRoundRect(
        color = Color(0xFF1F1A2BL),
        topLeft = Offset(phonePos.x - 3.5.dp.toPx(), phonePos.y - 7.dp.toPx()),
        size = Size(7.dp.toPx(), 15.dp.toPx()),
        cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
    )
    // Raised sleeve / forearm to the phone
    drawLine(
        color = coatColor,
        start = Offset(centerX + dir * 13.dp.toPx(), groundY - 36.dp.toPx() - bob * 0.5f),
        end = Offset(phonePos.x + dir * 1.5.dp.toPx(), phonePos.y + 4.dp.toPx()),
        strokeWidth = 7.dp.toPx(),
        cap = StrokeCap.Round,
    )
}
