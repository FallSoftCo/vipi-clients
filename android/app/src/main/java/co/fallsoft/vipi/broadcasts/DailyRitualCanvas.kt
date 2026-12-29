package co.fallsoft.vipi.broadcasts

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale

/**
 * Compact procedural `< 10 KB` watercolor scene specification for Floor `+1` Morning & Goodnight
 * Daily Greeting Rituals (`< 512 B` canonical JSON each).
 */
internal data class DailyRitualSceneSpec(
    val sceneId: String,
    val ritualKind: GreetingRitualKind,
    @StringRes val titleRes: Int,
    val skyTopArgb: Long,
    val skyMidArgb: Long,
    val skyHorizonArgb: Long,
    val accentPrimaryArgb: Long,
    val accentSecondaryArgb: Long,
    val silhouetteArgb: Long,
    val motifPositions: List<Pair<Float, Float>>,
) {
    fun toCompactProceduralJson(): String =
        BroadcastJson.ObjVal(
                mapOf(
                    "v" to BroadcastJson.IntVal(1),
                    "scene_id" to BroadcastJson.StrVal(sceneId),
                    "kind" to BroadcastJson.StrVal(ritualKind.wireName),
                    "sky" to
                        BroadcastJson.ArrVal(
                            listOf(
                                BroadcastJson.IntVal(skyTopArgb),
                                BroadcastJson.IntVal(skyMidArgb),
                                BroadcastJson.IntVal(skyHorizonArgb),
                            )
                        ),
                    "accents" to
                        BroadcastJson.ArrVal(
                            listOf(
                                BroadcastJson.IntVal(accentPrimaryArgb),
                                BroadcastJson.IntVal(accentSecondaryArgb),
                                BroadcastJson.IntVal(silhouetteArgb),
                            )
                        ),
                    "motifs" to
                        BroadcastJson.ArrVal(
                            motifPositions.map { (x, y) ->
                                BroadcastJson.ArrVal(
                                    listOf(
                                        BroadcastJson.IntVal((x * 1000f).toLong()),
                                        BroadcastJson.IntVal((y * 1000f).toLong()),
                                    )
                                )
                            }
                        ),
                )
            )
            .toCanonicalJson()

    val serializedByteCount: Int
        get() = toCompactProceduralJson().toByteArray(Charsets.UTF_8).size
}

/** Curated Guava & Ink procedural scene catalog (`< 10 KB` hard budget per scene). */
internal object DailyRitualProceduralCatalog {
    const val MAX_SCENE_SPEC_BYTES = 10_240

    val ALL_SCENES: List<DailyRitualSceneSpec> =
        listOf(
            DailyRitualSceneSpec(
                sceneId = "sunrise_bloom",
                ritualKind = GreetingRitualKind.MORNING,
                titleRes = R.string.broadcasts_ritual_scene_sunrise_bloom,
                skyTopArgb = 0xFFFCE3D2,
                skyMidArgb = 0xFFF6B7A4,
                skyHorizonArgb = 0xFFFFF5E8,
                accentPrimaryArgb = 0xFFE86F5C,
                accentSecondaryArgb = 0xFFF4C57C,
                silhouetteArgb = 0xFF6B3A4B,
                motifPositions = listOf(0.24f to 0.72f, 0.50f to 0.66f, 0.76f to 0.74f),
            ),
            DailyRitualSceneSpec(
                sceneId = "steaming_matcha",
                ritualKind = GreetingRitualKind.MORNING,
                titleRes = R.string.broadcasts_ritual_scene_steaming_matcha,
                skyTopArgb = 0xFFF8F1E5,
                skyMidArgb = 0xFFEADDC9,
                skyHorizonArgb = 0xFFD9E2C8,
                accentPrimaryArgb = 0xFF7B9A6D,
                accentSecondaryArgb = 0xFFF4EFE6,
                silhouetteArgb = 0xFF4A363D,
                motifPositions = listOf(0.42f to 0.44f, 0.50f to 0.36f, 0.58f to 0.42f),
            ),
            DailyRitualSceneSpec(
                sceneId = "gentle_rain",
                ritualKind = GreetingRitualKind.MORNING,
                titleRes = R.string.broadcasts_ritual_scene_gentle_rain,
                skyTopArgb = 0xFFDDE4E8,
                skyMidArgb = 0xFFE9E2DC,
                skyHorizonArgb = 0xFFF7ECE3,
                accentPrimaryArgb = 0xFF8AA2B2,
                accentSecondaryArgb = 0xFFF2C2A8,
                silhouetteArgb = 0xFF53404D,
                motifPositions =
                    listOf(0.20f to 0.25f, 0.38f to 0.35f, 0.60f to 0.28f, 0.78f to 0.40f),
            ),
            DailyRitualSceneSpec(
                sceneId = "starry_window",
                ritualKind = GreetingRitualKind.GOODNIGHT,
                titleRes = R.string.broadcasts_ritual_scene_starry_window,
                skyTopArgb = 0xFF221B22,
                skyMidArgb = 0xFF30252C,
                skyHorizonArgb = 0xFF48252E,
                accentPrimaryArgb = 0xFFF6DB8D,
                accentSecondaryArgb = 0xFFF4BAAA,
                silhouetteArgb = 0xFF181317,
                motifPositions =
                    listOf(
                        0.28f to 0.28f,
                        0.46f to 0.20f,
                        0.68f to 0.32f,
                        0.35f to 0.46f,
                        0.62f to 0.48f,
                    ),
            ),
            DailyRitualSceneSpec(
                sceneId = "paper_lanterns",
                ritualKind = GreetingRitualKind.GOODNIGHT,
                titleRes = R.string.broadcasts_ritual_scene_paper_lanterns,
                skyTopArgb = 0xFF221B22,
                skyMidArgb = 0xFF382B36,
                skyHorizonArgb = 0xFF5C3542,
                accentPrimaryArgb = 0xFFF5BAA0,
                accentSecondaryArgb = 0xFFF6DB8D,
                silhouetteArgb = 0xFF181317,
                motifPositions = listOf(0.26f to 0.42f, 0.52f to 0.34f, 0.76f to 0.46f),
            ),
            DailyRitualSceneSpec(
                sceneId = "fireflies",
                ritualKind = GreetingRitualKind.GOODNIGHT,
                titleRes = R.string.broadcasts_ritual_scene_fireflies,
                skyTopArgb = 0xFF201D20,
                skyMidArgb = 0xFF2E282C,
                skyHorizonArgb = 0xFF3E3136,
                accentPrimaryArgb = 0xFFF6DB8D,
                accentSecondaryArgb = 0xFFD8DCB4,
                silhouetteArgb = 0xFF161316,
                motifPositions =
                    listOf(
                        0.22f to 0.54f,
                        0.38f to 0.38f,
                        0.55f to 0.50f,
                        0.72f to 0.34f,
                        0.82f to 0.58f,
                    ),
            ),
        )

    private val BY_ID: Map<String, DailyRitualSceneSpec> = ALL_SCENES.associateBy { it.sceneId }

    fun resolve(sceneId: String, fallbackKind: GreetingRitualKind): DailyRitualSceneSpec =
        BY_ID[sceneId.trim().lowercase(Locale.ROOT)]
            ?: BY_ID[fallbackKind.defaultSceneId]
            ?: ALL_SCENES.first()

    fun scenesForKind(kind: GreetingRitualKind): List<DailyRitualSceneSpec> = ALL_SCENES.filter {
        it.ritualKind == kind
    }

    fun formatCrossTimezoneClock(bridge: CrossTimezoneRitualBridge): String? {
        if (!bridge.isBridgedAbroad || !bridge.isTimezoneShared) return null
        val zoneTail = bridge.peerZoneId?.substringAfterLast('/')?.replace('_', ' ') ?: return null
        val h = bridge.peerHour24 ?: return zoneTail
        val m = bridge.peerMinute ?: 0
        return String.format(Locale.US, "%s %02d:%02d", zoneTail, h, m)
    }
}

/** Procedural Guava & Ink watercolor canvas rendering a `< 10 KB` [DailyRitualSceneSpec]. */
@Composable
internal fun DailyRitualCanvas(
    spec: DailyRitualSceneSpec,
    modifier: Modifier = Modifier,
) {
    val sceneTitle = stringResource(spec.titleRes)
    Canvas(
        modifier =
            modifier.clip(RoundedCornerShape(20.dp)).semantics { contentDescription = sceneTitle }
    ) {
        drawSkyWash(spec)
        when (spec.sceneId) {
            "sunrise_bloom" -> drawSunriseBloom(spec)
            "steaming_matcha" -> drawSteamingMatcha(spec)
            "gentle_rain" -> drawGentleRain(spec)
            "paper_lanterns" -> drawPaperLanterns(spec)
            "fireflies" -> drawFireflies(spec)
            else -> drawStarryWindow(spec)
        }
    }
}

private fun DrawScope.drawSkyWash(spec: DailyRitualSceneSpec) {
    drawRect(
        brush =
            Brush.verticalGradient(
                colors =
                    listOf(
                        Color(spec.skyTopArgb),
                        Color(spec.skyMidArgb),
                        Color(spec.skyHorizonArgb),
                    )
            ),
        size = size,
    )
}

private fun DrawScope.drawSunriseBloom(spec: DailyRitualSceneSpec) {
    val sunCenter = Offset(size.width * 0.5f, size.height * 0.58f)
    drawCircle(
        color = Color(spec.accentSecondaryArgb).copy(alpha = 0.34f),
        radius = size.minDimension * 0.36f,
        center = sunCenter,
    )
    drawCircle(
        color = Color(spec.accentPrimaryArgb).copy(alpha = 0.88f),
        radius = size.minDimension * 0.21f,
        center = sunCenter,
    )
    val hill =
        Path().apply {
            moveTo(0f, size.height * 0.76f)
            quadraticTo(
                size.width * 0.32f,
                size.height * 0.58f,
                size.width * 0.65f,
                size.height * 0.74f,
            )
            quadraticTo(
                size.width * 0.84f,
                size.height * 0.82f,
                size.width,
                size.height * 0.70f,
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
    drawPath(hill, Color(spec.silhouetteArgb).copy(alpha = 0.22f))
    for ((nx, ny) in spec.motifPositions) {
        val blossom = Offset(size.width * nx, size.height * ny)
        drawLine(
            color = Color(spec.silhouetteArgb).copy(alpha = 0.55f),
            start = Offset(blossom.x, size.height),
            end = blossom,
            strokeWidth = 3f,
            cap = StrokeCap.Round,
        )
        drawCircle(Color(spec.accentPrimaryArgb), radius = 10f, center = blossom)
        drawCircle(Color(spec.accentSecondaryArgb), radius = 4.5f, center = blossom)
    }
}

private fun DrawScope.drawSteamingMatcha(spec: DailyRitualSceneSpec) {
    val saucerCenter = Offset(size.width * 0.5f, size.height * 0.78f)
    drawOval(
        color = Color(spec.silhouetteArgb).copy(alpha = 0.18f),
        topLeft = Offset(saucerCenter.x - size.width * 0.26f, saucerCenter.y - 12f),
        size = Size(size.width * 0.52f, 26f),
    )
    drawRoundRect(
        color = Color(spec.silhouetteArgb).copy(alpha = 0.85f),
        topLeft = Offset(size.width * 0.33f, size.height * 0.56f),
        size = Size(size.width * 0.34f, size.height * 0.23f),
        cornerRadius = CornerRadius(26f, 26f),
    )
    drawOval(
        color = Color(spec.accentPrimaryArgb),
        topLeft = Offset(size.width * 0.35f, size.height * 0.53f),
        size = Size(size.width * 0.30f, 22f),
    )
    for ((nx, ny) in spec.motifPositions) {
        val wisp =
            Path().apply {
                val x = size.width * nx
                val topY = size.height * (ny - 0.16f)
                val botY = size.height * (ny + 0.08f)
                moveTo(x, botY)
                cubicTo(x - 14f, (botY + topY) * 0.55f, x + 14f, (botY + topY) * 0.42f, x, topY)
            }
        drawPath(
            path = wisp,
            color = Color(spec.accentSecondaryArgb).copy(alpha = 0.78f),
            style = Stroke(width = 4f, cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawGentleRain(spec: DailyRitualSceneSpec) {
    drawCircle(
        color = Color(spec.accentSecondaryArgb).copy(alpha = 0.42f),
        radius = size.minDimension * 0.34f,
        center = Offset(size.width * 0.76f, size.height * 0.72f),
    )
    for ((idx, pair) in spec.motifPositions.withIndex()) {
        val x = size.width * pair.first
        val y = size.height * pair.second
        drawLine(
            color = Color(spec.accentPrimaryArgb).copy(alpha = 0.58f),
            start = Offset(x, y),
            end = Offset(x - 18f, y + 48f + idx * 4f),
            strokeWidth = 3f,
            cap = StrokeCap.Round,
        )
    }
    drawRect(
        color = Color(spec.silhouetteArgb).copy(alpha = 0.20f),
        topLeft = Offset(0f, size.height * 0.84f),
        size = Size(size.width, size.height * 0.16f),
    )
}

private fun DrawScope.drawStarryWindow(spec: DailyRitualSceneSpec) {
    val moon = Offset(size.width * 0.66f, size.height * 0.32f)
    drawCircle(Color(spec.accentPrimaryArgb), radius = size.minDimension * 0.13f, center = moon)
    drawCircle(
        Color(spec.skyMidArgb),
        radius = size.minDimension * 0.11f,
        center = Offset(moon.x + size.minDimension * 0.05f, moon.y - size.minDimension * 0.03f),
    )
    for ((nx, ny) in spec.motifPositions) {
        drawCircle(
            color = Color(spec.accentPrimaryArgb).copy(alpha = 0.85f),
            radius = 3.5f,
            center = Offset(size.width * nx, size.height * ny),
        )
    }
    drawRoundRect(
        color = Color(spec.silhouetteArgb),
        topLeft = Offset(10f, 10f),
        size = Size(size.width - 20f, size.height - 20f),
        cornerRadius = CornerRadius(28f, 28f),
        style = Stroke(width = 12f),
    )
}

private fun DrawScope.drawPaperLanterns(spec: DailyRitualSceneSpec) {
    drawRect(
        color = Color(spec.silhouetteArgb).copy(alpha = 0.34f),
        topLeft = Offset(0f, size.height * 0.74f),
        size = Size(size.width, size.height * 0.26f),
    )
    for ((nx, ny) in spec.motifPositions) {
        val cx = size.width * nx
        val cy = size.height * ny
        drawCircle(
            color = Color(spec.accentSecondaryArgb).copy(alpha = 0.24f),
            radius = 34f,
            center = Offset(cx, cy),
        )
        drawRoundRect(
            color = Color(spec.accentPrimaryArgb),
            topLeft = Offset(cx - 16f, cy - 22f),
            size = Size(32f, 44f),
            cornerRadius = CornerRadius(12f, 12f),
        )
        drawOval(
            color = Color(spec.accentSecondaryArgb).copy(alpha = 0.35f),
            topLeft = Offset(cx - 18f, size.height * 0.80f),
            size = Size(36f, 10f),
        )
    }
}

private fun DrawScope.drawFireflies(spec: DailyRitualSceneSpec) {
    for (i in 0..5) {
        val x = size.width * (0.12f + i * 0.15f)
        drawLine(
            color = Color(spec.silhouetteArgb).copy(alpha = 0.65f),
            start = Offset(x, size.height),
            end = Offset(x + (if (i % 2 == 0) 10f else -8f), size.height * 0.54f),
            strokeWidth = 4f,
            cap = StrokeCap.Round,
        )
    }
    for ((nx, ny) in spec.motifPositions) {
        val center = Offset(size.width * nx, size.height * ny)
        drawCircle(
            color = Color(spec.accentPrimaryArgb).copy(alpha = 0.26f),
            radius = 20f,
            center = center,
        )
        drawCircle(color = Color(spec.accentPrimaryArgb), radius = 5f, center = center)
    }
}

/** Single-layer Morning / Goodnight watercolor postcard (zero eyebrows, zero nested sub-cards). */
@Composable
internal fun DailyRitualClusterCard(
    cluster: BroadcastDeckCard.RitualClusterCard,
    keepsakeLedger: RitualKeepsakeLedger,
    onReciprocateRitual: (GreetingRitualKind, String?) -> Unit,
    onReplyPrivately: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val lead = cluster.entries.firstOrNull()
    val spec =
        DailyRitualProceduralCatalog.resolve(
            sceneId = lead?.sceneId ?: cluster.window.defaultSceneId,
            fallbackKind = cluster.window,
        )
    val reciprocateKind = lead?.crossTimezoneBridge?.recommendedReciprocationKind ?: cluster.window
    val reciprocateLabel =
        stringResource(
            if (reciprocateKind == GreetingRitualKind.MORNING) {
                R.string.broadcasts_ritual_reciprocate_morning
            } else {
                R.string.broadcasts_ritual_reciprocate_night
            }
        )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.incomingOutline),
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            DailyRitualCanvas(
                spec = spec,
                modifier = Modifier.fillMaxWidth().height(176.dp),
            )
            Spacer(Modifier.height(16.dp))
            val visibleEntries = cluster.entries.take(4)
            for ((idx, entry) in visibleEntries.withIndex()) {
                if (idx > 0) {
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.separator))
                    Spacer(Modifier.height(12.dp))
                }
                RitualGreetingMemberRow(
                    entry = entry,
                    milestone = keepsakeLedger.unlockedMilestones(entry.senderId).maxOrNull(),
                    onQuickReply = {
                        onReplyPrivately(
                            entry.broadcastId,
                            if (entry.ritualKind == GreetingRitualKind.MORNING) "Good morning!"
                            else "Goodnight!",
                        )
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.separator))
            Spacer(Modifier.height(6.dp))
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { role = Role.Button }
                        .clickable { onReciprocateRitual(reciprocateKind, lead?.broadcastId) },
            ) {
                Text(
                    text = reciprocateLabel,
                    color = palette.action,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun RitualGreetingMemberRow(
    entry: RitualClusterEntry,
    milestone: Int?,
    onQuickReply: () -> Unit,
) {
    val palette = vipiPalette()
    val abroadClock =
        DailyRitualProceduralCatalog.formatCrossTimezoneClock(entry.crossTimezoneBridge)
    val note = entry.note

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier =
                        Modifier.size(32.dp)
                            .clip(CircleShape)
                            .background(palette.avatars[entry.senderId.hashCode().and(3)]),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = entry.senderDisplayName.take(1).uppercase(Locale.ROOT),
                        color = palette.avatarInk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }
                Text(
                    text = entry.senderDisplayName,
                    color = palette.ink,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (abroadClock != null) {
                    Text(
                        text = abroadClock,
                        color = palette.secondary,
                        fontSize = 12.sp,
                    )
                }
            }
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { role = Role.Button }
                        .clickable(onClick = onQuickReply)
                        .padding(start = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.broadcasts_reply_send_cta),
                    color = palette.action,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                )
            }
        }
        if (!note.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(text = note, color = palette.ink, fontSize = 14.sp, lineHeight = 20.sp)
        }
        if (milestone != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.broadcasts_ritual_keepsake_stamp, milestone),
                color = palette.secondary,
                fontSize = 11.sp,
            )
        }
    }
}

/**
 * Interactive Daily Ritual bottom sheet opened directly when tapping the luminous Sun or Moon on
 * the Living Horizon (Home, Full Horizon, DM Chat, Group Chat, Broadcasts) or from Place & Rituals
 * Studio.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DailyRitualModalSheet(
    ritualKind: GreetingRitualKind,
    initialSceneId: String? = null,
    onSendRitual: (GreetingRitualKind, String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = vipiPalette()
    val view = LocalView.current
    val scenes = remember(ritualKind) { DailyRitualProceduralCatalog.scenesForKind(ritualKind) }
    var selectedSceneId by
        remember(ritualKind, initialSceneId) {
            mutableStateOf(
                DailyRitualProceduralCatalog.resolve(
                        initialSceneId ?: ritualKind.defaultSceneId,
                        ritualKind,
                    )
                    .sceneId
            )
        }
    var noteDraft by remember(ritualKind) { mutableStateOf("") }
    val activeSpec =
        remember(selectedSceneId, ritualKind) {
            DailyRitualProceduralCatalog.resolve(selectedSceneId, ritualKind)
        }
    val headingRes =
        if (ritualKind == GreetingRitualKind.MORNING) R.string.ritual_strip_morning_prompt
        else R.string.ritual_strip_night_prompt
    val sendRes =
        if (ritualKind == GreetingRitualKind.MORNING) R.string.ritual_strip_morning_cta
        else R.string.ritual_strip_night_cta

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.surface,
        contentColor = palette.ink,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .testTag("daily-ritual-modal-sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(headingRes),
                color = palette.ink,
                fontFamily = FontFamily.Serif,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            DailyRitualCanvas(
                spec = activeSpec,
                modifier = Modifier.fillMaxWidth().height(184.dp),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(scenes, key = { it.sceneId }) { candidate ->
                    val selected = candidate.sceneId == selectedSceneId
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) palette.practiceFill else palette.subdued,
                        border =
                            BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) palette.action else palette.separator,
                            ),
                        modifier =
                            Modifier.heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    VipiHaptics.selectionTick(view)
                                    selectedSceneId = candidate.sceneId
                                },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(candidate.titleRes),
                                color = if (selected) palette.practiceInk else palette.ink,
                                fontSize = 13.sp,
                                fontWeight =
                                    if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
            OutlinedTextField(
                value = noteDraft,
                onValueChange = { noteDraft = it.take(120) },
                singleLine = true,
                label = { Text(stringResource(R.string.broadcasts_toolbar_placeholder)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    VipiHaptics.sendCommit(view)
                    onSendRitual(
                        ritualKind,
                        selectedSceneId,
                        noteDraft.trim().takeIf { it.isNotEmpty() },
                    )
                    onDismiss()
                },
                shape = RoundedCornerShape(16.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.action,
                        contentColor = palette.surface,
                    ),
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("daily-ritual-modal-send"),
            ) {
                Text(text = stringResource(sendRes), fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
