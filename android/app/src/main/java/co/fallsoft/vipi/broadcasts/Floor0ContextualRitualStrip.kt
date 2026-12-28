package co.fallsoft.vipi.broadcasts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

/**
 * Whisper-quiet contextual Daily Ritual strip mounted on **Floor `0` (Chat Floor)** directly below
 * the low sight-line Living Horizon strip and above the list of chats.
 *
 * Surfaces ONLY when [DailyRitualMomentPolicy.evaluate] resolves an active morning sunrise, evening
 * twilight lantern, or active transit check-in moment — zero nested cards, zero ALL-CAPS eyebrows,
 * one gentle tap to send or dismiss.
 */
@Composable
internal fun Floor0ContextualRitualStrip(
    moment: DailyRitualContextualMoment,
    onSendMoment: (DailyRitualContextualMoment) -> Unit,
    onDismissMoment: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val bgColor = MaterialTheme.colorScheme.background
    val surfaceIsDark =
        (0.299f * bgColor.red + 0.587f * bgColor.green + 0.114f * bgColor.blue) < 0.5f
    val isNight = moment.kind == DailyRitualMomentKind.GOODNIGHT_LANTERN
    val useDarkPalette = surfaceIsDark || isNight
    val bgBrush =
        when (moment.kind) {
            DailyRitualMomentKind.MORNING_SUNRISE ->
                if (surfaceIsDark)
                    Brush.horizontalGradient(listOf(Color(0xFF342224L), Color(0xFF442B28L)))
                else Brush.horizontalGradient(listOf(Color(0xFFFDF2E4L), Color(0xFFF9E6D4L)))
            DailyRitualMomentKind.GOODNIGHT_LANTERN ->
                Brush.horizontalGradient(listOf(Color(0xFF241B2CL), Color(0xFF36273DL)))
            DailyRitualMomentKind.ON_MY_WAY ->
                if (surfaceIsDark)
                    Brush.horizontalGradient(listOf(Color(0xFF1E2A23L), Color(0xFF28382FL)))
                else Brush.horizontalGradient(listOf(Color(0xFFF3F5EEL), Color(0xFFEAEFE3L)))
        }
    val inkColor = if (useDarkPalette) Color(0xFFFDF3E6L) else Color(0xFF231720L)
    val subColor = if (useDarkPalette) Color(0xFFD7C4CFL) else Color(0xFF6B535EL)
    val pillFill =
        when (moment.kind) {
            DailyRitualMomentKind.MORNING_SUNRISE ->
                if (surfaceIsDark) Color(0xFFE37352L) else Color(0xFFC24D3CL)
            DailyRitualMomentKind.GOODNIGHT_LANTERN -> Color(0xFFF2B562L)
            DailyRitualMomentKind.ON_MY_WAY ->
                if (surfaceIsDark) Color(0xFF8DB59AL) else Color(0xFF476953L)
        }
    val pillInk = if (useDarkPalette) Color(0xFF1F1624L) else Color(0xFFFFFCF7L)
    val borderColor =
        when {
            isNight -> Color(0xFFF2B562L).copy(alpha = 0.26f)
            surfaceIsDark && moment.kind == DailyRitualMomentKind.MORNING_SUNRISE ->
                Color(0xFFE37352L).copy(alpha = 0.30f)
            surfaceIsDark -> Color(0xFF8DB59AL).copy(alpha = 0.28f)
            else -> Color(0xFF3B2430L).copy(alpha = 0.12f)
        }

    val fallbackKind = moment.ritualKind ?: GreetingRitualKind.MORNING
    val spec = DailyRitualProceduralCatalog.resolve(moment.sceneId, fallbackKind)
    val promptText =
        if (moment.peerSenderNames.isNotEmpty()) {
            val joined = moment.peerSenderNames.joinToString(", ")
            if (isNight) stringResource(R.string.ritual_strip_peers_night, joined)
            else stringResource(R.string.ritual_strip_peers_morning, joined)
        } else {
            when (moment.kind) {
                DailyRitualMomentKind.MORNING_SUNRISE ->
                    stringResource(R.string.ritual_strip_morning_prompt)
                DailyRitualMomentKind.GOODNIGHT_LANTERN ->
                    stringResource(R.string.ritual_strip_night_prompt)
                DailyRitualMomentKind.ON_MY_WAY ->
                    stringResource(R.string.ritual_strip_transit_prompt)
            }
        }
    val ctaText =
        when (moment.kind) {
            DailyRitualMomentKind.MORNING_SUNRISE ->
                stringResource(R.string.ritual_strip_morning_cta)
            DailyRitualMomentKind.GOODNIGHT_LANTERN ->
                stringResource(R.string.ritual_strip_night_cta)
            DailyRitualMomentKind.ON_MY_WAY -> stringResource(R.string.ritual_strip_transit_cta)
        }
    val dismissA11y = stringResource(R.string.ritual_strip_dismiss_a11y)

    Box(
        modifier =
            modifier.fillMaxWidth().background(bgBrush).testTag("floor0-contextual-ritual-strip"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier.widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                    )
                    .padding(start = 12.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
        ) {
            DailyRitualCanvas(
                spec = spec,
                modifier =
                    Modifier.size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(12.dp)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = promptText,
                    color = inkColor,
                    fontFamily = FontFamily.Serif,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val abroadClock = moment.abroadClockLabel
                if (!abroadClock.isNullOrBlank()) {
                    Text(
                        text = abroadClock,
                        color = subColor,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { role = Role.Button }
                        .clickable {
                            VipiHaptics.sendCommit(view)
                            onSendMoment(moment)
                        },
            ) {
                Box(
                    modifier =
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(pillFill)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = ctaText,
                        color = pillInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = dismissA11y
                        }
                        .clickable {
                            VipiHaptics.selectionTick(view)
                            onDismissMoment(moment.momentKey)
                        },
            ) {
                Text(text = "×", color = subColor, fontSize = 16.sp)
            }
        }
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(1.dp)
                    .align(Alignment.BottomCenter)
                    .background(borderColor)
        )
    }
}
